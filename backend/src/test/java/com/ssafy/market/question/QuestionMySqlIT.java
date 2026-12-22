package com.ssafy.market.question;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.ErrorCode;
import com.ssafy.market.question.dto.request.QuestionPatchRequest;
import com.ssafy.market.question.dto.request.QuestionWriteRequest;
import com.ssafy.market.question.dto.response.QuestionCounts;
import com.ssafy.market.question.dto.response.QuestionResponse;
import com.ssafy.market.question.error.QuestionErrorCode;
import com.ssafy.market.question.mapper.QuestionMapper;
import com.ssafy.market.question.service.QuestionService;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Opt-in real MySQL writes on newly generated fixtures only, using production buyer and seller
 * question/answer services. No schema changes or foreign-key disabling. Existing row fingerprints
 * remain in memory; raw existing values are never selected into Java or printed. AUTO_INCREMENT
 * gaps are intentionally left intact after cleanup.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.order.expiration.enabled=false",
      "app.security.allowed-origins=http://127.0.0.1:5186",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
@EnabledIfSystemProperty(named = "qa97.mysql.write", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class QuestionMySqlIT {
  private static final List<String> TABLES =
      List.of(
          "categories",
          "category_certification_types",
          "members",
          "member_roles",
          "seller_profiles",
          "products",
          "sales",
          "product_questions",
          "question_answers");
  @Autowired private QuestionService service;
  @Autowired private com.ssafy.market.question.service.AnswerService answers;
  @Autowired private QuestionMapper mapper;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PlatformTransactionManager transactionManager;

  @org.springframework.beans.factory.annotation.Value("${local.server.port}")
  private int httpPort;

  @Autowired private com.ssafy.market.auth.security.MemberJwtService jwt;
  @Autowired private com.ssafy.market.auth.security.SignedCsrfService csrf;
  @Autowired private org.springframework.context.ApplicationContext context;

  private final Map<String, List<Long>> created = new LinkedHashMap<>();
  private final Map<String, Map<String, String>> originals = new LinkedHashMap<>();
  private final String tag = "qa97-" + UUID.randomUUID();
  private long categoryId;
  private long sellerId;
  private long otherSellerId;
  private long buyerId;
  private long otherBuyerId;
  private long saleId;

  @BeforeAll
  void createOwnedBaseFixtures() {
    assertThat(
            context.getBeansOfType(com.ssafy.market.order.service.OrderExpirationScheduler.class))
        .as("Existing orders must never be expired by this test server")
        .isEmpty();
    assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("wiggle_market");
    for (String table : TABLES) {
      originals.put(table, fingerprints(table));
    }
    tx().executeWithoutResult(status -> {
      long parent =
          insert(
              "categories",
              "INSERT INTO categories (code,name) VALUES (?, 'QA97 test parent')",
              tag + "-p");
      categoryId =
          insert(
              "categories",
              "INSERT INTO categories (parent_id,code,name) VALUES (?, ?, 'QA97 test leaf')",
              parent,
              tag + "-l");
      jdbc.update(
          """
          INSERT INTO category_certification_types
            (category_id,certification_type,number_required,lookup_supported,
             allow_cert_empty,allow_unsupported,match_required,guidance)
          VALUES (?, 'SAFETY_CONFIRMATION', 1, 1, 0, 0, 1, 'QA97 test only')
          """,
          categoryId);
      sellerId = member(1, "SELLER");
      otherSellerId = member(2, "SELLER");
      buyerId = member(3, "MEMBER");
      otherBuyerId = member(4, "MEMBER");
      for (long seller : List.of(sellerId, otherSellerId)) {
        jdbc.update(
            """
            INSERT INTO seller_profiles
              (member_id,legal_name,postal_code,road_address_enc,display_name,introduction,customer_phone)
            VALUES (?, 'QA97 test seller', '00000', 'QA97 test placeholder', 'QA97 test store', 'QA97 test only', '09900000000')
            """,
            seller);
      }
    });
  }

  @BeforeEach
  void createOwnedSale() {
    tx().executeWithoutResult(status -> {
      long product =
          insert(
              "products",
              """
              INSERT INTO products
                (seller_id,category_id,name,quality_assurance,description_doc,certification_type,certification_number)
              VALUES (?, ?, 'QA97 test product', 'QA97 test only', JSON_OBJECT('type','doc'), 'SAFETY_CONFIRMATION', 'QA97-TEST')
              """,
              sellerId,
              categoryId);
      saleId =
          insert(
              "sales",
              """
              INSERT INTO sales
                (seller_id,product_id,title,category_id,unit_price,supply_quantity,per_member_limit,
                 starts_at,ends_at,delivery_fee,dispatch_notice)
              VALUES (?, ?, 'QA97 test sale', ?, 100, 10, 1,
                 UTC_TIMESTAMP(6)-INTERVAL 1 HOUR, UTC_TIMESTAMP(6)+INTERVAL 1 DAY, 0, 'QA97 test only')
              """,
              sellerId,
              product,
              categoryId);
    });
  }

  @AfterAll
  void deleteOnlyOwnedFixturesAndVerifyOriginals() {
    tx().executeWithoutResult(status -> {
      for (long sale : ids("sales")) {
        jdbc.update("UPDATE product_questions SET answer_id=NULL WHERE sale_id=?", sale);
        jdbc.update(
            """
            DELETE a FROM question_answers a
            JOIN product_questions q ON q.id=a.question_id WHERE q.sale_id=?
            """,
            sale);
        jdbc.update("DELETE FROM product_questions WHERE sale_id=?", sale);
        jdbc.update("DELETE FROM sales WHERE id=?", sale);
      }
      for (long product : ids("products")) {
        jdbc.update("DELETE FROM products WHERE id=?", product);
      }
      for (long member : ids("members")) {
        jdbc.update("DELETE FROM seller_profiles WHERE member_id=?", member);
        jdbc.update("DELETE FROM member_roles WHERE member_id=?", member);
        jdbc.update("DELETE FROM members WHERE id=?", member);
      }
      if (categoryId != 0) {
        jdbc.update("DELETE FROM category_certification_types WHERE category_id=?", categoryId);
      }
      List<Long> categories = ids("categories");
      for (int i = categories.size() - 1; i >= 0; i--) {
        jdbc.update("DELETE FROM categories WHERE id=?", categories.get(i));
      }
    });
    for (var entry : originals.entrySet()) {
      Map<String, String> after = fingerprints(entry.getKey());
      assertThat(after.entrySet().containsAll(entry.getValue().entrySet()))
          .as("Every original row remains unchanged in %s", entry.getKey())
          .isTrue();
    }
    for (String table : List.of("categories", "members", "products", "sales")) {
      for (long id : ids(table)) {
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM " + quote(table) + " WHERE id=?", Long.class, id))
            .as("Owned fixture removed from %s", table)
            .isZero();
      }
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM members WHERE naver_subject LIKE ?", Long.class, tag + "%"))
        .as("No members remain for this test run")
        .isZero();
    System.out.printf(
        "QA97_MYSQL: %s; original rows preserved in %d tables; owned fixtures remaining=0%n",
        jdbc.queryForObject("SELECT VERSION()", String.class), originals.size());
  }

  @Test
  @EnabledIfSystemProperty(named = "qa146.browser", matches = "true")
  void realBrowserUsesHttpCookiesCsrfAndMysqlWithoutApiMocks() throws Exception {
    java.nio.file.Path frontend = java.nio.file.Path.of("../frontend").toAbsolutePath().normalize();
    Process browser =
        new ProcessBuilder("node", "e2e/integration/seller-questions.mysql.mjs")
            .directory(frontend.toFile())
            .redirectErrorStream(true)
            .start();
    var output =
        new java.util.concurrent.FutureTask<Void>(() -> {
          try (var reader = browser.inputReader()) {
            reader.lines().forEach(System.out::println);
          }
          return null;
        });
    Thread.startVirtualThread(output);
    try {
      // Only generated fixture IDs and credentials; pipe directly, never persist or print them.
      Map<String, Object> fixture =
          Map.of(
              "port", httpPort,
              "saleId", Long.toString(saleId),
              "seller", browserIdentity(sellerId),
              "otherSeller", browserIdentity(otherSellerId),
              "buyer", browserIdentity(buyerId));
      try (var input = browser.getOutputStream()) {
        input.write(new tools.jackson.databind.ObjectMapper().writeValueAsBytes(fixture));
      }
      assertThat(browser.waitFor(180, TimeUnit.SECONDS)).as("Real browser completed").isTrue();
      output.get(15, TimeUnit.SECONDS);
      assertThat(browser.exitValue()).as("Real HTTP browser scenarios passed").isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM product_questions WHERE sale_id=?", Long.class, saleId))
          .isEqualTo(25L);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM product_questions WHERE sale_id=? AND deleted_at IS NOT NULL AND title IS NULL AND body IS NULL AND answer_id IS NULL",
                  Long.class,
                  saleId))
          .isEqualTo(1L);
    } finally {
      // Stop all possible fixture writers before @AfterAll removes the owned sale.
      browser.descendants().forEach(ProcessHandle::destroyForcibly);
      if (browser.isAlive()) browser.destroyForcibly();
      assertThat(browser.waitFor(15, TimeUnit.SECONDS)).as("Browser writer stopped").isTrue();
    }
  }

  private Map<String, String> browserIdentity(long member) {
    String auth = jwt.issue(member);
    return Map.of("auth", auth, "csrf", csrf.issue(auth));
  }

  @Test
  void persistsQuestionsAndPrivateCountsWithStablePaginationAndPartialEdits() {
    QuestionResponse first = create("first");
    QuestionResponse second = create("second");
    service.create(
        otherBuyerId,
        Long.toString(saleId),
        new QuestionWriteRequest("other buyer", "private test body"));
    long secondId = Long.parseLong(second.id());
    long answerId = reply(secondId);
    jdbc.update(
        "UPDATE product_questions SET created_at='2026-01-01 00:00:00.000000' WHERE id IN (?,?)",
        Long.parseLong(first.id()),
        secondId);
    var all = service.list(buyerId, Long.toString(saleId), null, 1, 1);
    assertThat(all.items()).extracting(QuestionResponse::id).containsExactly(second.id());
    assertThat(all.hasNext()).isTrue();
    assertThat(all.counts()).isEqualTo(new QuestionCounts(2, 1, 1));
    var waiting = service.list(buyerId, Long.toString(saleId), "WAITING", 1, 20);
    assertThat(waiting.items()).extracting(QuestionResponse::id).containsExactly(first.id());
    assertThat(waiting.counts()).isEqualTo(all.counts());
    assertThat(
            service
                .list(buyerId, Long.toString(saleId), "ANSWERED", 1, 20)
                .items()
                .getFirst()
                .currentAnswer()
                .id())
        .isEqualTo(Long.toString(answerId));
    assertThat(service.list(buyerId, Long.toString(saleId), null, 3, 1).items()).isEmpty();
    assertThat(service.detail(viewer(sellerId, MemberRole.SELLER), second.id()).canDelete())
        .isFalse();
    assertCode(
        () -> service.detail(viewer(otherBuyerId, MemberRole.MEMBER), first.id()),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    assertCode(
        () -> service.detail(viewer(otherSellerId, MemberRole.SELLER), first.id()),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    assertCode(
        () -> service.update(buyerId, second.id(), patch("blocked", null)),
        QuestionErrorCode.QUESTION_ALREADY_ANSWERED);
    var edited = service.update(buyerId, first.id(), patch("new title", null));
    assertThat(edited.title()).isEqualTo("new title");
    assertThat(edited.body()).isEqualTo("test body");
    var noOp = service.update(buyerId, first.id(), patch("new title", null));
    assertThat(noOp.updatedAt()).isEqualTo(edited.updatedAt());
    assertThat(service.update(buyerId, first.id(), patch(null, "new body")).body())
        .isEqualTo("new body");
    assertThat(
            jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE sale_id=?", Long.class, saleId))
        .isZero();
  }

  @Test
  void validatesUnicodeBoundariesAndErasesCurrentAnswerWhileKeepingDeletedHistory() {
    var q =
        service.create(
            buyerId,
            Long.toString(saleId),
            new QuestionWriteRequest("😀".repeat(100), "가".repeat(1000)));
    long id = Long.parseLong(q.id());
    assertThat(
            jdbc.queryForObject(
                "SELECT CHAR_LENGTH(title) FROM product_questions WHERE id=?", Integer.class, id))
        .isEqualTo(100);
    assertCode(
        () ->
            service.create(
                buyerId, Long.toString(saleId), new QuestionWriteRequest("가".repeat(101), "body")),
        CommonErrorCode.INVALID_INPUT);
    assertCode(
        () -> service.update(buyerId, q.id(), patch(null, "가".repeat(1001))),
        CommonErrorCode.INVALID_INPUT);
    long oldAnswer = reply(id);
    removeReply(id, oldAnswer);
    assertThat(service.detail(viewer(buyerId, MemberRole.MEMBER), q.id()).updatedAt())
        .isEqualTo(q.updatedAt());
    assertThat(service.update(buyerId, q.id(), patch("editable again", null)).canEdit()).isTrue();
    long currentAnswer = reply(id);
    assertThat(currentAnswer).isNotEqualTo(oldAnswer);
    assertCode(() -> service.delete(otherBuyerId, q.id()), CommonErrorCode.RESOURCE_NOT_FOUND);
    service.delete(buyerId, q.id());
    assertErased(id, currentAnswer);
    assertThat(
            jdbc.queryForObject(
                "SELECT body FROM question_answers WHERE id=?", String.class, oldAnswer))
        .isNull();
    var deletedAt =
        jdbc.queryForObject(
            "SELECT deleted_at FROM product_questions WHERE id=?", java.sql.Timestamp.class, id);
    service.delete(buyerId, q.id());
    assertThat(
            jdbc.queryForObject(
                "SELECT deleted_at FROM product_questions WHERE id=?",
                java.sql.Timestamp.class,
                id))
        .isEqualTo(deletedAt);
    assertCode(
        () -> service.detail(viewer(buyerId, MemberRole.MEMBER), q.id()),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    assertCode(() -> service.delete(otherBuyerId, q.id()), CommonErrorCode.RESOURCE_NOT_FOUND);
    assertThat(service.list(buyerId, Long.toString(saleId), null, 1, 20).counts())
        .isEqualTo(new QuestionCounts(0, 0, 0));
  }

  @Test
  void committedAnswerBlocksConcurrentEditAfterActualRowLockWait() throws Exception {
    long id = Long.parseLong(create("answer first").id());
    Race result =
        race(
            id,
            () -> reply(id),
            () -> service.update(buyerId, Long.toString(id), patch("must not persist", null)));
    assertThat(result.second()).isEqualTo(QuestionErrorCode.QUESTION_ALREADY_ANSWERED);
    var q = service.detail(viewer(buyerId, MemberRole.MEMBER), Long.toString(id));
    assertThat(q.title()).isEqualTo("answer first");
    assertThat(q.currentAnswer()).isNotNull();
  }

  @Test
  void editCommitsBeforeWaitingAnswerAndAnswerLinkDoesNotChangeQuestionTime() throws Exception {
    long id = Long.parseLong(create("edit first").id());
    Race result =
        race(
            id,
            () -> service.update(buyerId, Long.toString(id), patch("edited before answer", null)),
            () -> reply(id));
    var beforeAnswer = (QuestionResponse) result.first();
    var after = service.detail(viewer(buyerId, MemberRole.MEMBER), Long.toString(id));
    assertThat(after.title()).isEqualTo("edited before answer");
    assertThat(after.updatedAt()).isEqualTo(beforeAnswer.updatedAt());
    assertThat(after.currentAnswer()).isNotNull();
  }

  @Test
  void answerCommitsBeforeWaitingDeleteAndBothBodiesAreErased() throws Exception {
    long id = Long.parseLong(create("answer then delete").id());
    Race result = race(id, () -> reply(id), () -> delete(id));
    assertThat(result.second()).isEqualTo("DELETED");
    assertErased(id, (Long) result.first());
  }

  @Test
  void deleteCommitsBeforeWaitingAnswerAndNoAnswerIsInserted() throws Exception {
    long id = Long.parseLong(create("delete then answer").id());
    Race result = race(id, () -> delete(id), () -> reply(id));
    assertThat(result.second()).isEqualTo(QuestionErrorCode.QUESTION_DELETED);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM question_answers WHERE question_id=?", Long.class, id))
        .isZero();
    assertThat(
            jdbc.queryForObject("SELECT body FROM product_questions WHERE id=?", String.class, id))
        .isNull();
  }

  @Test
  void simultaneousRepeatedDeletesConvergeWithoutChangingDeletionTimestamp() throws Exception {
    long id = Long.parseLong(create("duplicate deletes").id());
    long answer = reply(id);
    Race result =
        race(
            id,
            () -> {
              delete(id);
              return jdbc.queryForObject(
                  "SELECT deleted_at FROM product_questions WHERE id=?",
                  java.sql.Timestamp.class,
                  id);
            },
            () -> delete(id));
    assertThat(result.second()).isEqualTo("DELETED");
    assertErased(id, answer);
    assertThat(
            jdbc.queryForObject(
                "SELECT deleted_at FROM product_questions WHERE id=?",
                java.sql.Timestamp.class,
                id))
        .isEqualTo(result.first());
  }

  @Test
  void editThenDeleteRaceLeavesNoOriginalOrEditedBody() throws Exception {
    long id = Long.parseLong(create("edit delete").id());
    Race result =
        race(
            id,
            () -> service.update(buyerId, Long.toString(id), patch(null, "edited body")),
            () -> delete(id));
    assertThat(result.second()).isEqualTo("DELETED");
    assertThat(
            jdbc.queryForObject("SELECT body FROM product_questions WHERE id=?", String.class, id))
        .isNull();
  }

  @Test
  void deleteThenEditRaceRejectsEditAndDoesNotRestoreBody() throws Exception {
    long id = Long.parseLong(create("delete edit").id());
    Race result =
        race(
            id,
            () -> delete(id),
            () -> service.update(buyerId, Long.toString(id), patch("must not restore", null)));
    assertThat(result.second()).isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
    assertThat(
            jdbc.queryForObject("SELECT title FROM product_questions WHERE id=?", String.class, id))
        .isNull();
  }

  @Test
  void forcedRollbackRestoresBothQuestionAndCurrentAnswer() {
    var before = create("rollback");
    long id = Long.parseLong(before.id());
    long answer = reply(id);
    var answered = service.detail(viewer(buyerId, MemberRole.MEMBER), before.id());
    assertThatThrownBy(() ->
            tx().executeWithoutResult(status -> {
              service.delete(buyerId, before.id());
              assertErased(id, answer);
              throw new IllegalStateException("QA97 injected failure before commit");
            }))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("QA97 injected failure before commit");
    assertThat(service.detail(viewer(buyerId, MemberRole.MEMBER), before.id())).isEqualTo(answered);
    service.delete(buyerId, before.id());
    assertErased(id, answer);
  }

  @Test
  void concurrentReaderSeesCommittedQuestionAndAnswerUntilDeletionCommits() throws Exception {
    var q = create("read while deleting");
    long id = Long.parseLong(q.id());
    reply(id);
    var before = service.detail(viewer(buyerId, MemberRole.MEMBER), q.id());
    CountDownLatch deleted = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      Future<?> writer =
          pool.submit(() ->
              tx().executeWithoutResult(status -> {
                service.delete(buyerId, q.id());
                deleted.countDown();
                await(release);
              }));
      await(deleted);
      assertThat(service.detail(viewer(buyerId, MemberRole.MEMBER), q.id())).isEqualTo(before);
      release.countDown();
      writer.get(10, TimeUnit.SECONDS);
      assertCode(
          () -> service.detail(viewer(buyerId, MemberRole.MEMBER), q.id()),
          CommonErrorCode.RESOURCE_NOT_FOUND);
    } finally {
      release.countDown();
      stop(pool);
    }
  }

  private record Race(Object first, Object second) {}

  /**
   * Hold the first transaction open; require a distinct second DB connection to wait for its lock.
   */
  private Race race(long questionId, Supplier<Object> first, Supplier<Object> second)
      throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch locked = new CountDownLatch(1),
        release = new CountDownLatch(1),
        entered = new CountDownLatch(1);
    AtomicLong firstConnection = new AtomicLong(), secondConnection = new AtomicLong();
    try {
      Future<Object> owner =
          pool.submit(() ->
              tx().execute(status -> {
                firstConnection.set(jdbc.queryForObject("SELECT CONNECTION_ID()", Long.class));
                mapper.lockQuestion(questionId).orElseThrow();
                Object result = first.get();
                locked.countDown();
                await(release);
                return result;
              }));
      await(locked);
      Future<Object> waiter =
          pool.submit(() -> {
            try {
              return tx().execute(status -> {
                secondConnection.set(jdbc.queryForObject("SELECT CONNECTION_ID()", Long.class));
                entered.countDown();
                return second.get();
              });
            } catch (ApiException ex) {
              return ex.errorCode();
            }
          });
      await(entered);
      assertThat(firstConnection.get()).isNotEqualTo(secondConnection.get());
      assertThatThrownBy(() -> waiter.get(250, TimeUnit.MILLISECONDS))
          .isInstanceOf(TimeoutException.class);
      release.countDown();
      return new Race(owner.get(10, TimeUnit.SECONDS), waiter.get(10, TimeUnit.SECONDS));
    } finally {
      release.countDown();
      stop(pool);
    }
  }

  private long reply(long id) {
    return Long.parseLong(
        answers
            .create(
                sellerId,
                Long.toString(id),
                new com.ssafy.market.question.dto.request.AnswerWriteRequest("test reply body"))
            .currentAnswer()
            .id());
  }

  private void removeReply(long id, long answer) {
    answers.delete(sellerId, Long.toString(answer));
  }

  @Test
  void sellerAnswerLifecycleKeepsQuestionTimestampAndProtectsNewAnswer() {
    var q = create("seller lifecycle");
    long id = Long.parseLong(q.id());
    long old = reply(id);
    assertCode(() -> reply(id), QuestionErrorCode.ANSWER_EXISTS);
    assertCode(
        () ->
            answers.update(
                otherSellerId,
                Long.toString(old),
                new com.ssafy.market.question.dto.request.AnswerWriteRequest("hidden")),
        CommonErrorCode.RESOURCE_NOT_FOUND);
    answers.update(
        sellerId,
        Long.toString(old),
        new com.ssafy.market.question.dto.request.AnswerWriteRequest("😀".repeat(2000)));
    assertThat(service.detail(viewer(buyerId, MemberRole.MEMBER), q.id()).updatedAt())
        .isEqualTo(q.updatedAt());
    removeReply(id, old);
    assertThat(service.detail(viewer(buyerId, MemberRole.MEMBER), q.id()).answerStatus())
        .isEqualTo("WAITING");
    long current = reply(id);
    answers.delete(sellerId, Long.toString(old));
    assertThat(service.detail(viewer(buyerId, MemberRole.MEMBER), q.id()).currentAnswer().id())
        .isEqualTo(Long.toString(current));
    assertThat(service.detail(viewer(buyerId, MemberRole.MEMBER), q.id()).updatedAt())
        .isEqualTo(q.updatedAt());
    assertCode(
        () ->
            answers.update(
                sellerId,
                Long.toString(old),
                new com.ssafy.market.question.dto.request.AnswerWriteRequest("old")),
        CommonErrorCode.STATE_CONFLICT);
    service.delete(buyerId, q.id());
    assertThat(service.sellerDetail(sellerId, Long.toString(saleId), q.id()))
        .isInstanceOf(com.ssafy.market.question.dto.response.DeletedQuestionResponse.class);
    answers.delete(sellerId, Long.toString(current));
  }

  @Test
  void concurrentDuplicateAnswersCreateOnlyOneRow() throws Exception {
    long id = Long.parseLong(create("duplicate answers").id());
    Race result = race(id, () -> reply(id), () -> reply(id));
    assertThat(result.second()).isEqualTo(QuestionErrorCode.ANSWER_EXISTS);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM question_answers WHERE question_id=?", Long.class, id))
        .isEqualTo(1L);
  }

  @Test
  void delayedDeleteOfOldAnswerWaitsForNewAnswerAndPreservesIt() throws Exception {
    long id = Long.parseLong(create("old delete race").id());
    long old = reply(id);
    removeReply(id, old);
    Race result =
        race(
            id,
            () -> reply(id),
            () -> {
              answers.delete(sellerId, Long.toString(old));
              return "REPEATED";
            });
    assertThat(result.second()).isEqualTo("REPEATED");
    assertThat(
            service
                .detail(viewer(buyerId, MemberRole.MEMBER), Long.toString(id))
                .currentAnswer()
                .id())
        .isEqualTo(result.first().toString());
  }

  private String delete(long id) {
    service.delete(buyerId, Long.toString(id));
    return "DELETED";
  }

  private QuestionResponse create(String title) {
    return service.create(
        buyerId, Long.toString(saleId), new QuestionWriteRequest(title, "test body"));
  }

  private AuthenticatedMember viewer(long id, MemberRole role) {
    return new AuthenticatedMember(id, role);
  }

  private QuestionPatchRequest patch(String title, String body) {
    var request = new QuestionPatchRequest();
    request.setTitle(title);
    request.setBody(body);
    return request;
  }

  private void assertErased(long id, long answer) {
    assertThat(
            jdbc.queryForObject(
                "SELECT title IS NULL AND body IS NULL AND answer_id IS NULL AND deleted_at IS NOT NULL FROM product_questions WHERE id=?",
                Boolean.class,
                id))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT body IS NULL AND deleted_at IS NOT NULL FROM question_answers WHERE id=? AND question_id=?",
                Boolean.class,
                answer,
                id))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT q.deleted_at=a.deleted_at FROM product_questions q JOIN question_answers a ON a.question_id=q.id WHERE q.id=? AND a.id=?",
                Boolean.class,
                id,
                answer))
        .isTrue();
  }

  private void assertCode(Runnable operation, ErrorCode code) {
    assertThatThrownBy(operation::run)
        .isInstanceOfSatisfying(
            ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(code));
  }

  private TransactionTemplate tx() {
    var template = new TransactionTemplate(transactionManager);
    template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    template.setTimeout(15);
    return template;
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(10, TimeUnit.SECONDS))
        throw new IllegalStateException("QA97 synchronization timed out");
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("QA97 interrupted", ex);
    }
  }

  private static void stop(ExecutorService pool) throws InterruptedException {
    pool.shutdownNow();
    assertThat(pool.awaitTermination(15, TimeUnit.SECONDS))
        .as("All fixture writers stopped before cleanup")
        .isTrue();
  }

  private long member(int serial, String role) {
    String digits = UUID.randomUUID().toString().replaceAll("[^0-9]", "");
    String phone = "099" + (digits + "00000000").substring(0, 8);
    long id =
        insert(
            "members",
            "INSERT INTO members (naver_subject,name,email,phone,nickname,region) VALUES (?, 'QA97 test member', ?, ?, ?, 'QA97 test region')",
            tag + "-" + serial,
            tag + "-" + serial + "@example.invalid",
            phone,
            "qa97" + tag.substring(5, 15) + serial);
    jdbc.update("INSERT INTO member_roles (member_id,role_code) VALUES (?,?)", id, role);
    return id;
  }

  private synchronized long insert(String table, String sql, Object... args) {
    var holder = new GeneratedKeyHolder();
    jdbc.update(
        connection -> {
          PreparedStatement statement =
              connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
          for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
          return statement;
        },
        holder);
    long id = Objects.requireNonNull(holder.getKey()).longValue();
    created.computeIfAbsent(table, unused -> new ArrayList<>()).add(id);
    return id;
  }

  private List<Long> ids(String table) {
    return created.getOrDefault(table, List.of());
  }

  private Map<String, String> fingerprints(String table) {
    List<String> columns =
        jdbc.queryForList(
            "SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? ORDER BY ORDINAL_POSITION",
            String.class,
            table);
    List<String> keys =
        jdbc.queryForList(
            "SELECT COLUMN_NAME FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND CONSTRAINT_NAME='PRIMARY' ORDER BY ORDINAL_POSITION",
            String.class,
            table);
    assertThat(columns).isNotEmpty();
    assertThat(keys).isNotEmpty();
    String keyColumns = keys.stream().map(QuestionMySqlIT::quote).collect(Collectors.joining(","));
    String allColumns =
        columns.stream().map(QuestionMySqlIT::quote).collect(Collectors.joining(","));
    Map<String, String> result = new LinkedHashMap<>();
    jdbc.query(
        "SELECT CAST(JSON_ARRAY("
            + keyColumns
            + ") AS CHAR) AS row_key, SHA2(CAST(JSON_ARRAY("
            + allColumns
            + ") AS CHAR),256) AS row_digest FROM "
            + quote(table),
        rs -> {
          result.put(rs.getString("row_key"), rs.getString("row_digest"));
        });
    return result;
  }

  private static String quote(String identifier) {
    return "`" + identifier.replace("`", "``") + "`";
  }
}
