package com.ssafy.market.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.report.dto.request.CreateReportRequest;
import com.ssafy.market.report.dto.response.CreateReportResponse;
import com.ssafy.market.report.dto.response.MyReportResponse;
import com.ssafy.market.report.error.ReportErrorCode;
import com.ssafy.market.report.service.ReportService;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.test.context.ActiveProfiles;

/**
 * Opt-in real MySQL integration tests on synthetic fixtures only. Deletes only rows created by each
 * test in {@link #cleanupFixtures()}.
 */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.order.expiration.enabled=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
@EnabledIfSystemProperty(named = "report.mysql.write.enabled", matches = "true")
class ReportMySqlIT {

  @Autowired private ReportService reportService;
  @Autowired private JdbcTemplate jdbc;

  private final List<Long> reportIds = new ArrayList<>();
  private final List<Long> conversationIds = new ArrayList<>();
  private final List<Long> reservationIds = new ArrayList<>();
  private final List<Long> postIds = new ArrayList<>();
  private final List<Long> memberIds = new ArrayList<>();
  private Long regionId;
  private Long categoryId;

  @AfterEach
  void cleanupFixtures() {
    for (long id : reportIds) {
      jdbc.update("DELETE FROM reports WHERE id = ?", id);
    }
    for (long id : postIds) {
      jdbc.update("DELETE FROM reports WHERE trade_post_id = ?", id);
    }
    for (long id : conversationIds) {
      jdbc.update("DELETE FROM conversations WHERE id = ?", id);
    }
    for (long id : reservationIds) {
      jdbc.update("DELETE FROM trade_reservations WHERE id = ?", id);
    }
    for (long id : postIds) {
      jdbc.update("DELETE FROM trade_posts WHERE id = ?", id);
    }
    for (long id : memberIds) {
      jdbc.update("DELETE FROM members WHERE id = ?", id);
    }
    if (regionId != null) {
      jdbc.update("DELETE FROM regions WHERE id = ?", regionId);
      regionId = null;
    }
    if (categoryId != null) {
      jdbc.update("DELETE FROM categories WHERE id = ?", categoryId);
      categoryId = null;
    }
    reportIds.clear();
    conversationIds.clear();
    reservationIds.clear();
    postIds.clear();
    memberIds.clear();
  }

  @Test
  void directPostReportListsNewestFirstAndProtectsDetailFromOtherMembers() {
    String marker = "rep122-" + UUID.randomUUID().toString().substring(0, 12);
    createBaseCatalog(marker);
    long authorId = insertMember(marker, 0);
    long reporterId = insertMember(marker, 1);
    long outsiderId = insertMember(marker, 2);
    long firstPostId = insertTradePost(authorId, marker + "-p1", "AVAILABLE");
    long secondPostId = insertTradePost(authorId, marker + "-p2", "AVAILABLE");

    CreateReportResponse first =
        reportService.createReport(
            reporterId,
            new CreateReportRequest(String.valueOf(firstPostId), null, "OTHER", "첫 번째 신고"));
    reportIds.add(Long.parseLong(first.id()));

    CreateReportResponse second =
        reportService.createReport(
            reporterId,
            new CreateReportRequest(
                String.valueOf(secondPostId), null, "CONDITION_MISMATCH", "두 번째 신고"));
    reportIds.add(Long.parseLong(second.id()));

    var page = reportService.getMyReports(reporterId, 1, 20);
    assertThat(page.items()).hasSize(2);
    assertThat(page.items().get(0).id()).isEqualTo(second.id());
    assertThat(page.items().get(1).id()).isEqualTo(first.id());

    MyReportResponse detail = reportService.getMyReportDetail(reporterId, second.id());
    assertThat(detail.target().id()).isEqualTo(String.valueOf(secondPostId));
    assertThat(detail.reasonCode()).isEqualTo("CONDITION_MISMATCH");

    assertThatThrownBy(() -> reportService.getMyReportDetail(outsiderId, second.id()))
        .isInstanceOf(ApiException.class)
        .satisfies(ex ->
            assertThat(((ApiException) ex).errorCode())
                .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));
  }

  @Test
  void bidirectionalConversationReportsAndMultipleRequestersOnSamePostSucceed() {
    String marker = "rep122-" + UUID.randomUUID().toString().substring(0, 12);
    createBaseCatalog(marker);
    long authorId = insertMember(marker, 0);
    long requesterOneId = insertMember(marker, 1);
    long requesterTwoId = insertMember(marker, 2);
    long postId = insertTradePost(authorId, marker + "-post", "AVAILABLE");
    long convOneId = insertConversation(postId, requesterOneId);
    long convTwoId = insertConversation(postId, requesterTwoId);

    CreateReportResponse requesterReport =
        reportService.createReport(
            requesterOneId,
            new CreateReportRequest(
                String.valueOf(postId), String.valueOf(convOneId), "ADVANCE_PAYMENT", "선입금 요구"));
    reportIds.add(Long.parseLong(requesterReport.id()));

    CreateReportResponse authorReportOne =
        reportService.createReport(
            authorId,
            new CreateReportRequest(
                String.valueOf(postId), String.valueOf(convOneId), "NO_SHOW", "문의자1 노쇼"));
    reportIds.add(Long.parseLong(authorReportOne.id()));

    CreateReportResponse authorReportTwo =
        reportService.createReport(
            authorId,
            new CreateReportRequest(
                String.valueOf(postId),
                String.valueOf(convTwoId),
                "PERSONAL_DATA",
                "문의자2 개인정보 요구"));
    reportIds.add(Long.parseLong(authorReportTwo.id()));

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM reports WHERE trade_post_id = ?", Long.class, postId))
        .isEqualTo(3L);
  }

  @Test
  void reportCreationDoesNotChangeTradePostStatusOrReservation() {
    String marker = "rep122-" + UUID.randomUUID().toString().substring(0, 12);
    createBaseCatalog(marker);
    long authorId = insertMember(marker, 0);
    long requesterId = insertMember(marker, 1);
    long availablePostId = insertTradePost(authorId, marker + "-avail", "AVAILABLE");
    long reservedPostId = insertTradePost(authorId, marker + "-resv", "RESERVED");
    long reservationId =
        insert(
            "INSERT INTO trade_reservations (post_id, reserved_member_id, status) VALUES (?, ?, 'RESERVED')",
            reservedPostId,
            requesterId);
    reservationIds.add(reservationId);

    CreateReportResponse r1 =
        reportService.createReport(
            requesterId,
            new CreateReportRequest(String.valueOf(availablePostId), null, "OTHER", "판매중 글 신고"));
    CreateReportResponse r2 =
        reportService.createReport(
            requesterId,
            new CreateReportRequest(String.valueOf(reservedPostId), null, "NO_SHOW", "예약중 글 신고"));
    reportIds.add(Long.parseLong(r1.id()));
    reportIds.add(Long.parseLong(r2.id()));

    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM trade_posts WHERE id = ?", String.class, availablePostId))
        .isEqualTo("AVAILABLE");
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM trade_posts WHERE id = ?", String.class, reservedPostId))
        .isEqualTo("RESERVED");
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM trade_reservations WHERE id = ?", String.class, reservationId))
        .isEqualTo("RESERVED");
  }

  @Test
  void concurrentDuplicateReportAllowsOnlyOneAndReturns409ForOthers() throws Exception {
    String marker = "rep122-" + UUID.randomUUID().toString().substring(0, 12);
    createBaseCatalog(marker);
    long authorId = insertMember(marker, 0);
    long reporterId = insertMember(marker, 1);
    long postId = insertTradePost(authorId, marker + "-race", "AVAILABLE");

    List<String> outcomes =
        parallel(
            5,
            () -> {
              try {
                CreateReportResponse response =
                    reportService.createReport(
                        reporterId,
                        new CreateReportRequest(String.valueOf(postId), null, "OTHER", "동시 중복 신고"));
                return "CREATED:" + response.id();
              } catch (ApiException ex) {
                return ex.errorCode().code();
              }
            });

    long createdCount = outcomes.stream().filter(s -> s.startsWith("CREATED:")).count();
    long duplicateCount =
        outcomes.stream().filter(s -> ReportErrorCode.DUPLICATE_REPORT.code().equals(s)).count();

    assertThat(createdCount).isEqualTo(1L);
    assertThat(duplicateCount).isEqualTo(4L);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM reports WHERE reporter_id = ? AND trade_post_id = ? AND reported_member_id = ?",
                Long.class,
                reporterId,
                postId,
                authorId))
        .isEqualTo(1L);
  }

  private void createBaseCatalog(String marker) {
    categoryId =
        insert("INSERT INTO categories (code, name) VALUES (?, ?)", marker + "-cat", "REP122 cat");
    regionId =
        insert(
            "INSERT INTO regions (code, name, level) VALUES (?, ?, 'SIDO')",
            marker + "-reg",
            "REP122 reg");
  }

  private long insertMember(String marker, int index) {
    String unique = UUID.randomUUID().toString().replace("-", "");
    String phone =
        "000"
            + Long.toString(
                    Long.parseUnsignedLong(unique.substring(0, 12), 16) % 100000000L + 100000000L)
                .substring(1);
    long memberId =
        insert(
            "INSERT INTO members (naver_subject, name, email, phone, nickname, region) VALUES (?, ?, ?, ?, ?, ?)",
            marker + "-" + index,
            "synthetic",
            unique + "@example.invalid",
            phone,
            "r122" + unique.substring(0, 15),
            "synthetic");
    memberIds.add(memberId);
    return memberId;
  }

  private long insertTradePost(long authorId, String title, String status) {
    long postId =
        insert(
            "INSERT INTO trade_posts (author_id, category_id, region_id, trade_type, title, body, price, status) VALUES (?, ?, ?, 'GIVEAWAY', ?, ?, 0, ?)",
            authorId,
            categoryId,
            regionId,
            title,
            "synthetic body",
            status);
    postIds.add(postId);
    return postId;
  }

  private long insertConversation(long postId, long requesterId) {
    long conversationId =
        insert(
            "INSERT INTO conversations (post_id, requester_id) VALUES (?, ?)", postId, requesterId);
    conversationIds.add(conversationId);
    return conversationId;
  }

  private long insert(String sql, Object... params) {
    GeneratedKeyHolder key = new GeneratedKeyHolder();
    jdbc.update(
        connection -> {
          var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
          for (int i = 0; i < params.length; i++) {
            statement.setObject(i + 1, params[i]);
          }
          return statement;
        },
        key);
    return key.getKey().longValue();
  }

  private <T> List<T> parallel(int count, Callable<T> task) throws Exception {
    CountDownLatch ready = new CountDownLatch(count);
    CountDownLatch start = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(count)) {
      List<Future<T>> futures = new ArrayList<>();
      for (int i = 0; i < count; i++) {
        futures.add(
            executor.submit(() -> {
              ready.countDown();
              if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("start timeout");
              }
              return task.call();
            }));
      }
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      List<T> results = new ArrayList<>();
      for (Future<T> future : futures) {
        results.add(future.get(30, TimeUnit.SECONDS));
      }
      return results;
    }
  }
}
