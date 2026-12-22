package com.ssafy.market.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.trade.dto.request.TradeReservationConfirmRequest;
import com.ssafy.market.trade.dto.response.TradeReservationActionResponse;
import com.ssafy.market.trade.error.TradeErrorCode;
import com.ssafy.market.trade.service.TradeReservationConfirmResult;
import com.ssafy.market.trade.service.TradeReservationService;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.node.NullNode;
import tools.jackson.databind.node.StringNode;

/**
 * Explicit opt-in real MySQL 8.4 integration and concurrency verification for TRADE-08.
 *
 * <p>Run with: {@code ./mvnw -Dtest=TradeReservationMySqlIT test}
 */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
class TradeReservationMySqlIT {

  @Autowired private TradeReservationService tradeReservationService;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final List<Long> createdPostIds = new ArrayList<>();
  private final List<Long> createdMemberIds = new ArrayList<>();
  private final List<Long> createdCategoryIds = new ArrayList<>();
  private final List<Long> createdRegionIds = new ArrayList<>();

  private long leafCategoryId;
  private long regionId;
  private long authorId;
  private long requesterAId;
  private long requesterBId;
  private long sellerId;

  @BeforeEach
  void setUpBaseFixtures() {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    long parentCategoryId = insertCategory(null, "IT_TR_P_" + tag, "IT대분류");
    leafCategoryId = insertCategory(parentCategoryId, "IT_TR_L_" + tag, "IT품목");
    long sidoId = insertRegion(null, "99" + tag.substring(0, 4), "테스트시", "SIDO");
    regionId = insertRegion(sidoId, "99" + tag.substring(0, 6), "테스트구", "SIGUNGU");

    authorId = insertMember("it-author-" + tag, "작성자" + tag.substring(0, 4), "MEMBER");
    requesterAId = insertMember("it-reqA-" + tag, "상대A" + tag.substring(0, 4), "MEMBER");
    requesterBId = insertMember("it-reqB-" + tag, "상대B" + tag.substring(0, 4), "MEMBER");
    sellerId = insertMember("it-seller-" + tag, "업체" + tag.substring(0, 4), "SELLER");
  }

  @AfterEach
  void tearDownFixtures() {
    for (Long postId : createdPostIds) {
      jdbcTemplate.update(
          "DELETE m FROM messages m INNER JOIN conversations c ON c.id = m.conversation_id WHERE c.post_id = ?",
          postId);
      jdbcTemplate.update("DELETE FROM conversations WHERE post_id = ?", postId);
      jdbcTemplate.update("DELETE FROM trade_reservations WHERE post_id = ?", postId);
      jdbcTemplate.update("DELETE FROM trade_posts WHERE id = ?", postId);
    }
    for (Long memberId : createdMemberIds) {
      jdbcTemplate.update("DELETE FROM member_roles WHERE member_id = ?", memberId);
      jdbcTemplate.update("DELETE FROM members WHERE id = ?", memberId);
    }
    for (int i = createdRegionIds.size() - 1; i >= 0; i--) {
      jdbcTemplate.update("DELETE FROM regions WHERE id = ?", createdRegionIds.get(i));
    }
    for (int i = createdCategoryIds.size() - 1; i >= 0; i--) {
      jdbcTemplate.update("DELETE FROM categories WHERE id = ?", createdCategoryIds.get(i));
    }
    createdPostIds.clear();
    createdMemberIds.clear();
    createdRegionIds.clear();
    createdCategoryIds.clear();
  }

  @Test
  void concurrentConfirmForTwoDifferentConversationsAllowsExactlyOneReservationAndMessage()
      throws Exception {
    long postId = insertTradePost(authorId);
    long convA = insertConversation(postId, requesterAId);
    long convB = insertConversation(postId, requesterBId);
    AuthenticatedMember author = new AuthenticatedMember(authorId, MemberRole.MEMBER);

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      Future<Object> f1 =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            try {
              return tradeReservationService.confirmReservation(
                  author, String.valueOf(postId), confirmRequest(String.valueOf(convA), null));
            } catch (ApiException ex) {
              return ex;
            }
          });
      Future<Object> f2 =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            try {
              return tradeReservationService.confirmReservation(
                  author, String.valueOf(postId), confirmRequest(String.valueOf(convB), null));
            } catch (ApiException ex) {
              return ex;
            }
          });

      ready.await();
      start.countDown();

      Object r1 = f1.get();
      Object r2 = f2.get();

      List<Object> results = List.of(r1, r2);
      long successCount =
          results.stream().filter(TradeReservationConfirmResult.class::isInstance).count();
      long conflictCount =
          results.stream()
              .filter(obj ->
                  obj instanceof ApiException ex
                      && ex.errorCode() == TradeErrorCode.ALREADY_RESERVED)
              .count();
      assertThat(successCount).isEqualTo(1);
      assertThat(conflictCount).isEqualTo(1);

      TradeReservationConfirmResult winner =
          (TradeReservationConfirmResult)
              results.stream()
                  .filter(TradeReservationConfirmResult.class::isInstance)
                  .findFirst()
                  .orElseThrow();
      assertThat(winner.created()).isTrue();
      assertThat(winner.response().postStatus()).isEqualTo("RESERVED");

      Integer reservationCount =
          jdbcTemplate.queryForObject(
              "SELECT COUNT(*) FROM trade_reservations WHERE post_id = ?", Integer.class, postId);
      Integer messageCount =
          jdbcTemplate.queryForObject(
              """
              SELECT COUNT(*) FROM messages m
              INNER JOIN conversations c ON c.id = m.conversation_id
              WHERE c.post_id = ?
              """,
              Integer.class,
              postId);
      String postStatus =
          jdbcTemplate.queryForObject(
              "SELECT status FROM trade_posts WHERE id = ?", String.class, postId);

      assertThat(reservationCount).isEqualTo(1);
      assertThat(messageCount).isEqualTo(1);
      assertThat(postStatus).isEqualTo("RESERVED");
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void sameConversationReplayReturns200WithExistingReservationAndNoDuplicateMessage() {
    long postId = insertTradePost(authorId);
    long convA = insertConversation(postId, requesterAId);
    AuthenticatedMember author = new AuthenticatedMember(authorId, MemberRole.MEMBER);

    TradeReservationConfirmResult first =
        tradeReservationService.confirmReservation(
            author, String.valueOf(postId), confirmRequest(String.valueOf(convA), null));
    TradeReservationConfirmResult replay =
        tradeReservationService.confirmReservation(
            author, String.valueOf(postId), confirmRequest(String.valueOf(convA), null));

    assertThat(first.created()).isTrue();
    assertThat(replay.created()).isFalse();
    assertThat(replay.response().reservation().id()).isEqualTo(first.response().reservation().id());
    assertThat(replay.response().systemMessage().id())
        .isEqualTo(first.response().systemMessage().id());
    assertThat(replay.response().postStatus()).isEqualTo("RESERVED");

    Integer reservationCount =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM trade_reservations WHERE post_id = ?", Integer.class, postId);
    Integer messageCount =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM messages WHERE conversation_id = ?", Integer.class, convA);
    assertThat(reservationCount).isEqualTo(1);
    assertThat(messageCount).isEqualTo(1);
  }

  @Test
  void staleReplayAfterCancellationDoesNotCreateNewReservationAndExplicitNewExpectedIdSucceeds() {
    long postId = insertTradePost(authorId);
    long convA = insertConversation(postId, requesterAId);
    long convB = insertConversation(postId, requesterBId);
    AuthenticatedMember author = new AuthenticatedMember(authorId, MemberRole.MEMBER);

    TradeReservationConfirmResult first =
        tradeReservationService.confirmReservation(
            author, String.valueOf(postId), confirmRequest(String.valueOf(convA), null));
    String firstReservationId = first.response().reservation().id();

    // Simulate TRADE-09 cancellation
    LocalDateTime cancelTime =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    jdbcTemplate.update(
        "UPDATE trade_reservations SET status = 'CANCELLED', ended_at = ?, cancelled_by = ?, updated_at = ? WHERE id = ?",
        cancelTime,
        authorId,
        cancelTime,
        Long.parseLong(firstReservationId));
    jdbcTemplate.update(
        "UPDATE trade_posts SET status = 'AVAILABLE', updated_at = ? WHERE id = ?",
        cancelTime,
        postId);

    // Stale replay for same conversation A with expected_latest_reservation_id = null
    TradeReservationConfirmResult staleSameConv =
        tradeReservationService.confirmReservation(
            author, String.valueOf(postId), confirmRequest(String.valueOf(convA), null));
    assertThat(staleSameConv.created()).isFalse();
    assertThat(staleSameConv.response().reservation().id()).isEqualTo(firstReservationId);
    assertThat(staleSameConv.response().reservation().status()).isEqualTo("CANCELLED");
    assertThat(staleSameConv.response().postStatus()).isEqualTo("AVAILABLE");

    // Stale request for different conversation B with expected_latest_reservation_id = null
    assertThatThrownBy(() ->
            tradeReservationService.confirmReservation(
                author, String.valueOf(postId), confirmRequest(String.valueOf(convB), null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(TradeErrorCode.RESERVATION_PRECONDITION_FAILED);

    Integer countBeforeReconfirm =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM trade_reservations WHERE post_id = ?", Integer.class, postId);
    assertThat(countBeforeReconfirm).isEqualTo(1);

    // Explicit re-confirm with the new latest reservation ID succeeds
    TradeReservationConfirmResult reconfirmed =
        tradeReservationService.confirmReservation(
            author,
            String.valueOf(postId),
            confirmRequest(String.valueOf(convB), firstReservationId));
    assertThat(reconfirmed.created()).isTrue();
    assertThat(reconfirmed.response().reservation().id()).isNotEqualTo(firstReservationId);
    assertThat(reconfirmed.response().reservation().reservedMember().id())
        .isEqualTo(String.valueOf(requesterBId));
    assertThat(reconfirmed.response().postStatus()).isEqualTo("RESERVED");

    Integer countAfterReconfirm =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM trade_reservations WHERE post_id = ?", Integer.class, postId);
    assertThat(countAfterReconfirm).isEqualTo(2);
  }

  @Test
  void rejectsConversationFromAnotherPostNonAuthorAndNonMemberRequester() {
    long post1 = insertTradePost(authorId);
    long post2 = insertTradePost(authorId);
    long convOnPost2 = insertConversation(post2, requesterAId);
    long sellerConvOnPost1 = insertConversation(post1, sellerId);
    AuthenticatedMember author = new AuthenticatedMember(authorId, MemberRole.MEMBER);
    AuthenticatedMember otherMember = new AuthenticatedMember(requesterAId, MemberRole.MEMBER);

    // Conversation belongs to post2, requested against post1
    assertThatThrownBy(() ->
            tradeReservationService.confirmReservation(
                author, String.valueOf(post1), confirmRequest(String.valueOf(convOnPost2), null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    // Non-author tries to confirm
    assertThatThrownBy(() ->
            tradeReservationService.confirmReservation(
                otherMember,
                String.valueOf(post2),
                confirmRequest(String.valueOf(convOnPost2), null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    // Requester is SELLER, not MEMBER
    assertThatThrownBy(() ->
            tradeReservationService.confirmReservation(
                author,
                String.valueOf(post1),
                confirmRequest(String.valueOf(sellerConvOnPost1), null)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.STATE_CONFLICT);

    Integer totalReservations =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM trade_reservations WHERE post_id IN (?, ?)",
            Integer.class,
            post1,
            post2);
    assertThat(totalReservations).isEqualTo(0);
  }

  @Test
  void cancelReturnsPostToAvailableAllowsReconfirmAndPreservesSubsequentPostStatusOnStaleReplay() {
    long postId = insertTradePost(authorId);
    long convA = insertConversation(postId, requesterAId);
    long convB = insertConversation(postId, requesterBId);
    insertUserMessage(convA, requesterAId, 1L, "안녕하세요, 구매하고 싶어요.");
    insertUserMessage(convB, requesterBId, 1L, "저도 관심 있어요.");
    AuthenticatedMember author = new AuthenticatedMember(authorId, MemberRole.MEMBER);

    TradeReservationConfirmResult confirmedA =
        tradeReservationService.confirmReservation(
            author, String.valueOf(postId), confirmRequest(String.valueOf(convA), null));
    String reservationAId = confirmedA.response().reservation().id();

    TradeReservationActionResponse cancelledA =
        tradeReservationService.cancelReservation(author, reservationAId);
    assertThat(cancelledA.reservation().status()).isEqualTo("CANCELLED");
    assertThat(cancelledA.reservation().endedAt()).isNotNull();
    assertThat(cancelledA.postStatus()).isEqualTo("AVAILABLE");
    assertThat(cancelledA.systemMessage().systemEvent()).isEqualTo("CANCELLED");
    assertThat(cancelledA.systemMessage().body()).isEqualTo("거래 예약이 취소되었습니다.");
    assertThat(cancelledA.systemMessage().sequenceNo()).isEqualTo("3");

    Long cancelledBy =
        jdbcTemplate.queryForObject(
            "SELECT cancelled_by FROM trade_reservations WHERE id = ?",
            Long.class,
            Long.parseLong(reservationAId));
    assertThat(cancelledBy).isEqualTo(authorId);

    // Other requester's conversation and existing USER messages remain intact
    Integer convBMsgCount =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM messages WHERE conversation_id = ?", Integer.class, convB);
    assertThat(convBMsgCount).isEqualTo(1);

    // Reconfirm with requester B succeeds after cancellation
    TradeReservationConfirmResult confirmedB =
        tradeReservationService.confirmReservation(
            author, String.valueOf(postId), confirmRequest(String.valueOf(convB), reservationAId));
    assertThat(confirmedB.created()).isTrue();
    assertThat(confirmedB.response().postStatus()).isEqualTo("RESERVED");

    // Stale cancel replay on reservation A preserves current RESERVED post_status
    TradeReservationActionResponse staleReplay =
        tradeReservationService.cancelReservation(author, reservationAId);
    assertThat(staleReplay.reservation().id()).isEqualTo(reservationAId);
    assertThat(staleReplay.reservation().status()).isEqualTo("CANCELLED");
    assertThat(staleReplay.postStatus()).isEqualTo("RESERVED");
    assertThat(staleReplay.systemMessage().id()).isEqualTo(cancelledA.systemMessage().id());

    String dbPostStatus =
        jdbcTemplate.queryForObject(
            "SELECT status FROM trade_posts WHERE id = ?", String.class, postId);
    assertThat(dbPostStatus).isEqualTo("RESERVED");

    // Trying to complete already-cancelled reservation A fails with RESERVATION_CANCELLED
    assertThatThrownBy(() -> tradeReservationService.completeReservation(author, reservationAId))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(TradeErrorCode.RESERVATION_CANCELLED);

    Integer convAMsgCount =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM messages WHERE conversation_id = ?", Integer.class, convA);
    assertThat(convAMsgCount).isEqualTo(3);
  }

  @Test
  void completeIsIrreversibleIdempotentAndPreservesExistingConversations() {
    long postId = insertTradePost(authorId);
    long convA = insertConversation(postId, requesterAId);
    long convB = insertConversation(postId, requesterBId);
    insertUserMessage(convA, requesterAId, 1L, "직거래 가능할까요?");
    insertUserMessage(convB, requesterBId, 1L, "줄 서봅니다.");
    AuthenticatedMember author = new AuthenticatedMember(authorId, MemberRole.MEMBER);

    TradeReservationConfirmResult confirmed =
        tradeReservationService.confirmReservation(
            author, String.valueOf(postId), confirmRequest(String.valueOf(convA), null));
    String reservationId = confirmed.response().reservation().id();

    TradeReservationActionResponse completed =
        tradeReservationService.completeReservation(author, reservationId);
    assertThat(completed.reservation().status()).isEqualTo("COMPLETED");
    assertThat(completed.reservation().endedAt()).isNotNull();
    assertThat(completed.postStatus()).isEqualTo("COMPLETED");
    assertThat(completed.systemMessage().systemEvent()).isEqualTo("COMPLETED");
    assertThat(completed.systemMessage().body()).isEqualTo("거래가 완료되었습니다.");
    assertThat(completed.systemMessage().sequenceNo()).isEqualTo("3");

    Long cancelledBy =
        jdbcTemplate.queryForObject(
            "SELECT cancelled_by FROM trade_reservations WHERE id = ?",
            Long.class,
            Long.parseLong(reservationId));
    assertThat(cancelledBy).isNull();

    // Idempotent replay returns exact same result without duplicating system message
    TradeReservationActionResponse replay =
        tradeReservationService.completeReservation(author, reservationId);
    assertThat(replay.reservation().id()).isEqualTo(reservationId);
    assertThat(replay.systemMessage().id()).isEqualTo(completed.systemMessage().id());
    assertThat(replay.postStatus()).isEqualTo("COMPLETED");

    // Cannot cancel completed reservation or confirm new reservation on completed post
    assertThatThrownBy(() -> tradeReservationService.cancelReservation(author, reservationId))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(TradeErrorCode.RESERVATION_ALREADY_COMPLETED);
    assertThatThrownBy(() ->
            tradeReservationService.confirmReservation(
                author,
                String.valueOf(postId),
                confirmRequest(String.valueOf(convB), reservationId)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.STATE_CONFLICT);

    // Existing conversations and USER messages are preserved
    Integer convAMsgCount =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM messages WHERE conversation_id = ?", Integer.class, convA);
    Integer convBMsgCount =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM messages WHERE conversation_id = ?", Integer.class, convB);
    assertThat(convAMsgCount).isEqualTo(3);
    assertThat(convBMsgCount).isEqualTo(1);
  }

  @Test
  void buyerAndOtherMemberCannotCancelOrCompleteReservation() {
    long postId = insertTradePost(authorId);
    long convA = insertConversation(postId, requesterAId);
    AuthenticatedMember author = new AuthenticatedMember(authorId, MemberRole.MEMBER);
    AuthenticatedMember buyer = new AuthenticatedMember(requesterAId, MemberRole.MEMBER);
    AuthenticatedMember other = new AuthenticatedMember(requesterBId, MemberRole.MEMBER);

    TradeReservationConfirmResult confirmed =
        tradeReservationService.confirmReservation(
            author, String.valueOf(postId), confirmRequest(String.valueOf(convA), null));
    String reservationId = confirmed.response().reservation().id();

    assertThatThrownBy(() -> tradeReservationService.cancelReservation(buyer, reservationId))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
    assertThatThrownBy(() -> tradeReservationService.completeReservation(buyer, reservationId))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
    assertThatThrownBy(() -> tradeReservationService.cancelReservation(other, reservationId))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
    assertThatThrownBy(() -> tradeReservationService.completeReservation(other, reservationId))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    String dbPostStatus =
        jdbcTemplate.queryForObject(
            "SELECT status FROM trade_posts WHERE id = ?", String.class, postId);
    assertThat(dbPostStatus).isEqualTo("RESERVED");
  }

  @Test
  void concurrentCancelAndCompleteAllowsExactlyOneOutcomeAndSingleSystemMessage() throws Exception {
    long postId = insertTradePost(authorId);
    long convA = insertConversation(postId, requesterAId);
    AuthenticatedMember author = new AuthenticatedMember(authorId, MemberRole.MEMBER);

    TradeReservationConfirmResult confirmed =
        tradeReservationService.confirmReservation(
            author, String.valueOf(postId), confirmRequest(String.valueOf(convA), null));
    String reservationId = confirmed.response().reservation().id();

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      Future<Object> cancelFuture =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            try {
              return tradeReservationService.cancelReservation(author, reservationId);
            } catch (ApiException ex) {
              return ex;
            }
          });
      Future<Object> completeFuture =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            try {
              return tradeReservationService.completeReservation(author, reservationId);
            } catch (ApiException ex) {
              return ex;
            }
          });

      ready.await();
      start.countDown();

      Object cancelResult = cancelFuture.get();
      Object completeResult = completeFuture.get();

      boolean cancelWon = cancelResult instanceof TradeReservationActionResponse;
      boolean completeWon = completeResult instanceof TradeReservationActionResponse;
      assertThat(cancelWon ^ completeWon).isTrue();

      if (cancelWon) {
        assertThat(completeResult).isInstanceOf(ApiException.class);
        assertThat(((ApiException) completeResult).errorCode())
            .isEqualTo(TradeErrorCode.RESERVATION_CANCELLED);
        assertThat(
                jdbcTemplate.queryForObject(
                    "SELECT status FROM trade_posts WHERE id = ?", String.class, postId))
            .isEqualTo("AVAILABLE");
        assertThat(
                jdbcTemplate.queryForObject(
                    "SELECT status FROM trade_reservations WHERE id = ?",
                    String.class,
                    Long.parseLong(reservationId)))
            .isEqualTo("CANCELLED");
      } else {
        assertThat(cancelResult).isInstanceOf(ApiException.class);
        assertThat(((ApiException) cancelResult).errorCode())
            .isEqualTo(TradeErrorCode.RESERVATION_ALREADY_COMPLETED);
        assertThat(
                jdbcTemplate.queryForObject(
                    "SELECT status FROM trade_posts WHERE id = ?", String.class, postId))
            .isEqualTo("COMPLETED");
        assertThat(
                jdbcTemplate.queryForObject(
                    "SELECT status FROM trade_reservations WHERE id = ?",
                    String.class,
                    Long.parseLong(reservationId)))
            .isEqualTo("COMPLETED");
      }

      // 1 RESERVED + 1 winner (CANCELLED or COMPLETED) = exactly 2 system messages
      Integer totalMessages =
          jdbcTemplate.queryForObject(
              "SELECT COUNT(*) FROM messages WHERE conversation_id = ?", Integer.class, convA);
      assertThat(totalMessages).isEqualTo(2);
    } finally {
      pool.shutdownNow();
    }
  }

  private TradeReservationConfirmRequest confirmRequest(
      String conversationId, String expectedLatestReservationId) {
    TradeReservationConfirmRequest req = new TradeReservationConfirmRequest();
    req.setConversationId(StringNode.valueOf(conversationId));
    req.setExpectedLatestReservationId(
        expectedLatestReservationId == null
            ? NullNode.getInstance()
            : StringNode.valueOf(expectedLatestReservationId));
    return req;
  }

  private int phoneSeq = 0;

  private long insertCategory(Long parentId, String code, String name) {
    KeyHolder kh = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  "INSERT INTO categories (parent_id, code, name, display_order) VALUES (?, ?, ?, 1)",
                  Statement.RETURN_GENERATED_KEYS);
          if (parentId == null) {
            ps.setNull(1, java.sql.Types.BIGINT);
          } else {
            ps.setLong(1, parentId);
          }
          ps.setString(2, code);
          ps.setString(3, name);
          return ps;
        },
        kh);
    long id = kh.getKey().longValue();
    createdCategoryIds.add(id);
    return id;
  }

  private long insertRegion(Long parentId, String code, String name, String level) {
    KeyHolder kh = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  "INSERT INTO regions (parent_id, code, name, level) VALUES (?, ?, ?, ?)",
                  Statement.RETURN_GENERATED_KEYS);
          if (parentId == null) {
            ps.setNull(1, java.sql.Types.BIGINT);
          } else {
            ps.setLong(1, parentId);
          }
          ps.setString(2, code);
          ps.setString(3, name);
          ps.setString(4, level);
          return ps;
        },
        kh);
    long id = kh.getKey().longValue();
    createdRegionIds.add(id);
    return id;
  }

  private long insertMember(String naverSubject, String nickname, String roleCode) {
    String suffix =
        String.format(
            "%07d", (Math.abs(naverSubject.hashCode()) % 1000000) * 10 + (++phoneSeq % 10));
    String phone = "010" + suffix;
    KeyHolder kh = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO members (
                    naver_subject, name, email, phone, nickname, region
                  ) VALUES (?, ?, ?, ?, ?, '테스트구')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setString(1, naverSubject);
          ps.setString(2, nickname);
          ps.setString(3, naverSubject + "@test.local");
          ps.setString(4, phone);
          ps.setString(5, nickname);
          return ps;
        },
        kh);
    long id = kh.getKey().longValue();
    createdMemberIds.add(id);
    jdbcTemplate.update(
        "INSERT INTO member_roles (member_id, role_code) VALUES (?, ?)", id, roleCode);
    return id;
  }

  private long insertTradePost(long ownerId) {
    KeyHolder kh = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO trade_posts (
                    author_id, category_id, region_id, trade_type, title, body, price, meeting_place, status
                  ) VALUES (?, ?, ?, 'USED', 'IT 거래글', 'IT 본문', 10000, '테스트역', 'AVAILABLE')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setLong(1, ownerId);
          ps.setLong(2, leafCategoryId);
          ps.setLong(3, regionId);
          return ps;
        },
        kh);
    long id = kh.getKey().longValue();
    createdPostIds.add(id);
    return id;
  }

  private long insertConversation(long postId, long requesterId) {
    KeyHolder kh = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  "INSERT INTO conversations (post_id, requester_id) VALUES (?, ?)",
                  Statement.RETURN_GENERATED_KEYS);
          ps.setLong(1, postId);
          ps.setLong(2, requesterId);
          return ps;
        },
        kh);
    return kh.getKey().longValue();
  }

  private void insertUserMessage(long conversationId, long senderId, long seqNo, String body) {
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    jdbcTemplate.update(
        """
        INSERT INTO messages (
          conversation_id, kind, sender_id, client_request_id, reservation_id, system_event,
          sequence_no, body, created_at, updated_at
        ) VALUES (?, 'USER', ?, ?, NULL, NULL, ?, ?, ?, ?)
        """,
        conversationId,
        senderId,
        UUID.randomUUID().toString(),
        seqNo,
        body,
        now,
        now);
    jdbcTemplate.update(
        "UPDATE conversations SET last_sequence = ?, last_message_at = ?, updated_at = ? WHERE id = ?",
        seqNo,
        now,
        now,
        conversationId);
  }
}
