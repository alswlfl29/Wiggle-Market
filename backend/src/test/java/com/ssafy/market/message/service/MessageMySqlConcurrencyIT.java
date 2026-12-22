package com.ssafy.market.message.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.message.dto.request.SendMessageRequest;
import com.ssafy.market.message.mapper.MessageMapper;
import com.ssafy.market.trade.domain.NewSystemMessageCommand;
import com.ssafy.market.trade.mapper.TradeReservationMapper;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.node.StringNode;

/**
 * Requires explicit approval for fixture writes. Deletes only IDs created by this test;
 * AUTO_INCREMENT advances remain.
 */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
@EnabledIfSystemProperty(named = "message.mysql.write.enabled", matches = "true")
class MessageMySqlConcurrencyIT {
  @Autowired private MessageService service;
  @Autowired private MessageMapper messages;
  @Autowired private TradeReservationMapper reservations;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PlatformTransactionManager transactionManager;

  @Test
  void concurrentIdempotencySequencePagingSeenAndRollbackOnSyntheticFixtures() throws Exception {
    List<Long> memberIds = new ArrayList<>();
    List<Long> postIds = new ArrayList<>();
    List<Long> conversationIds = new ArrayList<>();
    Long categoryId = null, regionId = null;
    String marker = "msg120-" + UUID.randomUUID().toString().substring(0, 20);
    try {
      categoryId =
          insert("INSERT INTO categories (code,name) VALUES (?,?)", marker, "MSG120 synthetic");
      regionId =
          insert(
              "INSERT INTO regions (code,name,level) VALUES (?,?,'SIDO')",
              marker,
              "MSG120 synthetic");
      for (int i = 0; i < 3; i++) {
        String unique = UUID.randomUUID().toString().replace("-", "");
        String phone =
            "000"
                + Long.toString(
                        Long.parseUnsignedLong(unique.substring(0, 12), 16) % 100000000L
                            + 100000000L)
                    .substring(1);
        memberIds.add(
            insert(
                "INSERT INTO members (naver_subject,name,email,phone,nickname,region) VALUES (?,?,?,?,?,?)",
                marker + "-" + i,
                "synthetic",
                unique + "@example.invalid",
                phone,
                "m120" + unique.substring(0, 15),
                "synthetic"));
      }
      long author = memberIds.get(0), requester = memberIds.get(1), outsider = memberIds.get(2);
      for (int i = 0; i < 2; i++) {
        long post =
            insert(
                "INSERT INTO trade_posts (author_id,category_id,region_id,trade_type,title,body,price,status) VALUES (?,?,?,'GIVEAWAY',?,?,0,'AVAILABLE')",
                author,
                categoryId,
                regionId,
                marker,
                "synthetic");
        postIds.add(post);
        conversationIds.add(
            insert(
                "INSERT INTO conversations (post_id,requester_id) VALUES (?,?)", post, requester));
      }
      long first = conversationIds.get(0), second = conversationIds.get(1);
      String firstId = Long.toString(first), secondId = Long.toString(second);
      String sameUuid = UUID.randomUUID().toString();
      var repeated =
          parallel(8, () -> service.send(requester, firstId, request(sameUuid, " hello ")));
      assertThat(repeated.stream().filter(MessageSendResult::created).count()).isEqualTo(1);
      assertThat(repeated.stream().map(r -> r.message().id()).distinct().count()).isEqualTo(1);
      assertThat(
              service.send(author, firstId, request(sameUuid, "same UUID, other sender")).created())
          .isTrue();
      parallel(
          8,
          () -> service.send(requester, firstId, request(UUID.randomUUID().toString(), "fresh")));
      String changedUuid = UUID.randomUUID().toString();
      var conflicting =
          parallel(
              2,
              new Callable<String>() {
                private final java.util.concurrent.atomic.AtomicInteger number =
                    new java.util.concurrent.atomic.AtomicInteger();

                public String call() {
                  try {
                    service.send(
                        requester,
                        firstId,
                        request(changedUuid, "different-" + number.incrementAndGet()));
                    return "created";
                  } catch (ApiException ex) {
                    return ex.errorCode().code();
                  }
                }
              });
      assertThat(conflicting).containsExactlyInAnyOrder("created", "IDEMPOTENCY_CONFLICT");
      String globalUuid = UUID.randomUUID().toString();
      var destinations = new java.util.concurrent.atomic.AtomicInteger();
      var global =
          parallel(
              2,
              () -> {
                try {
                  service.send(
                      author,
                      destinations.incrementAndGet() == 1 ? firstId : secondId,
                      request(globalUuid, "global"));
                  return "created";
                } catch (ApiException ex) {
                  return ex.errorCode().code();
                }
              });
      assertThat(global).containsExactlyInAnyOrder("created", "IDEMPOTENCY_CONFLICT");
      assertContiguous(first);
      assertContiguous(second);

      TransactionTemplate tx = new TransactionTemplate(transactionManager);
      tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
      long reservation =
          insert(
              "INSERT INTO trade_reservations (post_id,reserved_member_id,status) VALUES (?,?,'RESERVED')",
              postIds.getFirst(),
              requester);
      // Exercise USER/SYSTEM writers competing for the same production conversation lock.
      var writer = new java.util.concurrent.atomic.AtomicInteger();
      parallel(
          2,
          () -> {
            if (writer.incrementAndGet() == 1)
              return service
                  .send(author, firstId, request(UUID.randomUUID().toString(), "author"))
                  .message()
                  .sequenceNo();
            return tx.execute(status -> {
              var state = reservations.lockConversationById(first).orElseThrow();
              long sequence = state.lastSequence() + 1;
              LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
              reservations.insertSystemMessage(
                  new NewSystemMessageCommand(
                      first, reservation, "RESERVED", sequence, "synthetic system", now));
              reservations.advanceConversationLastMessage(first, sequence, now);
              return Long.toString(sequence);
            });
          });
      assertContiguous(first);
      var before = messages.findConversation(first).orElseThrow();
      String rolledBack = UUID.randomUUID().toString();
      tx.executeWithoutResult(status -> {
        service.send(requester, firstId, request(rolledBack, "rollback"));
        status.setRollbackOnly();
      });
      assertThat(messages.findBySenderAndRequest(requester, rolledBack)).isEmpty();
      assertThat(messages.findConversation(first).orElseThrow().lastSequence())
          .isEqualTo(before.lastSequence());
      String longBody = "😀".repeat(65536);
      var longMessage =
          service.send(requester, firstId, request(UUID.randomUUID().toString(), longBody));
      assertThat(longMessage.message().body()).isEqualTo(longBody);
      assertThatThrownBy(() ->
              service.send(
                  requester, firstId, request(UUID.randomUUID().toString(), longBody + "x")))
          .isInstanceOf(ApiException.class);

      List<String> sequences = new ArrayList<>();
      String after = "0";
      boolean more;
      do {
        var page = service.history(requester, firstId, after, null, "3");
        page.items().forEach(m -> sequences.add(m.sequenceNo()));
        after = page.nextAfterSequence();
        more = page.hasMore();
      } while (more);
      assertThat(sequences).doesNotHaveDuplicates();
      assertThat(sequences.size())
          .isEqualTo(messages.findConversation(first).orElseThrow().lastSequence());
      var empty = service.history(requester, firstId, after, null, "3");
      assertThat(empty.items()).isEmpty();
      assertThat(empty.nextAfterSequence()).isEqualTo(after);
      var previous = service.history(requester, firstId, null, after, "3");
      assertThat(previous.items()).hasSize(3);
      assertThat(previous.items().stream().mapToLong(m -> Long.parseLong(m.sequenceNo())).toArray())
          .isSorted();
      assertThat(messages.findConversation(first).orElseThrow().requesterSeenSequence()).isZero();
      long newCount =
          jdbc.queryForObject(
              "SELECT COUNT(*) FROM messages WHERE conversation_id=? AND kind='USER' AND sender_id=?",
              Long.class,
              first,
              author);
      assertThat(service.saveSeen(requester, firstId, StringNode.valueOf("0")).newMessageCount())
          .isEqualTo(newCount);
      String last = after;
      var seenRequests = new java.util.concurrent.atomic.AtomicInteger();
      parallel(
          2,
          () ->
              service.saveSeen(
                  requester,
                  firstId,
                  StringNode.valueOf(seenRequests.incrementAndGet() == 1 ? "0" : last)));
      service.saveSeen(requester, firstId, StringNode.valueOf(last));
      assertThat(service.saveSeen(requester, firstId, StringNode.valueOf("0")).seenSequence())
          .isEqualTo(last);
      assertThat(service.saveSeen(requester, firstId, StringNode.valueOf(last)).newMessageCount())
          .isZero();
      assertThatThrownBy(() ->
              service.saveSeen(
                  requester, firstId, StringNode.valueOf(Long.toString(Long.parseLong(last) + 1))))
          .isInstanceOf(ApiException.class);
      assertThatThrownBy(() ->
              service.send(outsider, firstId, request(UUID.randomUUID().toString(), "forbidden")))
          .isInstanceOf(ApiException.class);
      assertThatThrownBy(() -> service.history(outsider, firstId, null, null, null))
          .isInstanceOf(ApiException.class);
      // Completed and soft-deleted posts retain messaging for existing participants.
      jdbc.update("UPDATE trade_posts SET status='COMPLETED' WHERE id=?", postIds.getFirst());
      assertThat(
              service
                  .send(requester, firstId, request(UUID.randomUUID().toString(), "completed"))
                  .created())
          .isTrue();
      jdbc.update("UPDATE trade_posts SET deleted_at=UTC_TIMESTAMP(6) WHERE id=?", postIds.get(1));
      assertThat(
              service
                  .send(requester, secondId, request(UUID.randomUUID().toString(), "deleted"))
                  .created())
          .isTrue();
      assertContiguous(first);
      assertContiguous(second);
    } finally {
      for (long id : conversationIds)
        jdbc.update("DELETE FROM messages WHERE conversation_id=?", id);
      for (long id : conversationIds) jdbc.update("DELETE FROM conversations WHERE id=?", id);
      for (long id : postIds) jdbc.update("DELETE FROM trade_reservations WHERE post_id=?", id);
      for (long id : postIds) jdbc.update("DELETE FROM trade_posts WHERE id=?", id);
      for (long id : memberIds) jdbc.update("DELETE FROM members WHERE id=?", id);
      if (regionId != null) jdbc.update("DELETE FROM regions WHERE id=?", regionId);
      if (categoryId != null) jdbc.update("DELETE FROM categories WHERE id=?", categoryId);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM members WHERE naver_subject LIKE ?",
                  Long.class,
                  marker + "%"))
          .isZero();
    }
  }

  private void assertContiguous(long conversation) {
    var sequences =
        jdbc.queryForList(
            "SELECT sequence_no FROM messages WHERE conversation_id=? ORDER BY sequence_no",
            Long.class,
            conversation);
    for (int i = 0; i < sequences.size(); i++) assertThat(sequences.get(i)).isEqualTo(i + 1L);
    assertThat(messages.findConversation(conversation).orElseThrow().lastSequence())
        .isEqualTo(sequences.size());
    if (!sequences.isEmpty()) {
      assertThat(
              jdbc.queryForObject(
                  """
                  SELECT COUNT(*) FROM conversations c JOIN messages m
                    ON m.conversation_id=c.id AND m.sequence_no=c.last_sequence
                  WHERE c.id=? AND c.last_message_at=m.created_at
                  """,
                  Long.class,
                  conversation))
          .isEqualTo(1);
    }
  }

  private long insert(String sql, Object... params) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.update(
        connection -> {
          var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
          for (int i = 0; i < params.length; i++) statement.setObject(i + 1, params[i]);
          return statement;
        },
        key);
    return key.getKey().longValue();
  }

  private SendMessageRequest request(String uuid, String body) {
    return new SendMessageRequest(StringNode.valueOf(uuid), StringNode.valueOf(body));
  }

  private <T> List<T> parallel(int count, Callable<T> task) throws Exception {
    CountDownLatch ready = new CountDownLatch(count), start = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(count)) {
      List<Future<T>> futures = new ArrayList<>();
      for (int i = 0; i < count; i++)
        futures.add(
            executor.submit(() -> {
              ready.countDown();
              if (!start.await(10, TimeUnit.SECONDS))
                throw new IllegalStateException("start timeout");
              return task.call();
            }));
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      List<T> results = new ArrayList<>();
      for (Future<T> future : futures) results.add(future.get(30, TimeUnit.SECONDS));
      return results;
    }
  }
}
