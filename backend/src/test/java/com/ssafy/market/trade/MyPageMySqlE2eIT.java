package com.ssafy.market.trade;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.batch.service.TicketingLogBatchRunner;
import com.ssafy.market.order.service.OrderExpirationScheduler;
import com.ssafy.market.trade.dto.request.TradeReservationConfirmRequest;
import com.ssafy.market.trade.service.TradeReservationConfirmResult;
import com.ssafy.market.trade.service.TradeReservationService;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.NullNode;
import tools.jackson.databind.node.StringNode;

/**
 * Opt-in real Chromium -> Vite proxy -> Spring Boot HTTP -> MySQL 8.4 E2E verification for issue
 * #121 (role-based My Page, TRADE-06 my posts, TRADE-07 my trade history, and logout).
 *
 * <p>Run with: {@code ./mvnw -Dtest=MyPageMySqlE2eIT -Dmypage121.mysql.write=true test}
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.order.expiration.enabled=false",
      "app.security.allowed-origins=http://127.0.0.1:5187",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
@EnabledIfSystemProperty(named = "mypage121.mysql.write", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class MyPageMySqlE2eIT {

  private static final List<String> TABLES =
      List.of(
          "categories",
          "regions",
          "members",
          "member_roles",
          "trade_posts",
          "conversations",
          "messages",
          "trade_reservations");

  @Autowired private TradeReservationService tradeReservationService;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MemberJwtService jwt;
  @Autowired private SignedCsrfService csrf;
  @Autowired private ApplicationContext context;
  @MockitoBean private TicketingLogBatchRunner ticketingLogBatchRunner;

  @Value("${local.server.port}")
  private int httpPort;

  private final String tag = "mp121-" + UUID.randomUUID().toString().substring(0, 8);
  private final Map<String, Map<String, String>> originalFingerprints = new LinkedHashMap<>();
  private final List<Long> createdPostIds = new ArrayList<>();
  private final List<Long> createdMemberIds = new ArrayList<>();
  private final List<Long> createdCategoryIds = new ArrayList<>();
  private final List<Long> createdRegionIds = new ArrayList<>();

  private int phoneSeq = 0;
  private long leafCategoryId;
  private long regionId;
  private long authorId;
  private long partnerAId;
  private long partnerBId;
  private long sellerId;
  private long adminId;

  private String authorNickname;
  private String partnerANickname;
  private String partnerBNickname;
  private long reservedPostId;
  private String reservedPostTitle;
  private String deletedPostTitle;
  private String deletedPostBodySecret;
  private long cancelledReservationId;
  private long reReservedReservationId;
  private long deletedCompletedReservationId;

  @BeforeAll
  void setUpOwnedFixtures() {
    assertThat(context.getBeansOfType(OrderExpirationScheduler.class))
        .as("Existing orders must never be expired by this test server")
        .isEmpty();
    assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("wiggle_market");
    for (String table : TABLES) {
      originalFingerprints.put(table, fingerprints(table));
    }

    String shortTag = tag.substring(tag.length() - 6);
    long parentCatId = insertCategory(null, "MP121_P_" + shortTag, "MP121대분류");
    leafCategoryId = insertCategory(parentCatId, "MP121_L_" + shortTag, "MP121품목");
    long sidoId = insertRegion(null, "98" + shortTag.substring(0, 4), "테스트시", "SIDO");
    regionId = insertRegion(sidoId, "98" + shortTag, "테스트구", "SIGUNGU");

    authorNickname = "작성자" + shortTag.substring(0, 4);
    partnerANickname = "첫상대" + shortTag.substring(0, 4);
    partnerBNickname = "재상대" + shortTag.substring(0, 4);
    authorId = insertMember(tag + "-author", authorNickname, "MEMBER");
    partnerAId = insertMember(tag + "-partnerA", partnerANickname, "MEMBER");
    partnerBId = insertMember(tag + "-partnerB", partnerBNickname, "MEMBER");
    sellerId = insertMember(tag + "-seller", "업체" + shortTag.substring(0, 4), "SELLER");
    adminId = insertMember(tag + "-admin", "관리" + shortTag.substring(0, 4), "ADMIN");

    AuthenticatedMember author = new AuthenticatedMember(authorId, MemberRole.MEMBER);

    // Post 1: Reserved after cancellation + re-reservation (2 separate reservation rows on same
    // post)
    reservedPostTitle = "MP121 하이체어 " + shortTag;
    reservedPostId = insertTradePost(authorId, reservedPostTitle, "MP121 정상 본문", "USED", 120000);
    long convA = insertConversation(reservedPostId, partnerAId);
    long convB = insertConversation(reservedPostId, partnerBId);
    insertUserMessage(convB, partnerBId, 1L, "재예약 문의드립니다");

    TradeReservationConfirmResult firstConfirm =
        tradeReservationService.confirmReservation(
            author, Long.toString(reservedPostId), confirmRequest(Long.toString(convA), null));
    cancelledReservationId = Long.parseLong(firstConfirm.response().reservation().id());

    tradeReservationService.cancelReservation(author, Long.toString(cancelledReservationId));

    TradeReservationConfirmResult secondConfirm =
        tradeReservationService.confirmReservation(
            author,
            Long.toString(reservedPostId),
            confirmRequest(Long.toString(convB), Long.toString(cancelledReservationId)));
    reReservedReservationId = Long.parseLong(secondConfirm.response().reservation().id());

    // Post 2: Available giveaway post (shows in TRADE-06 All, hidden under RESERVED filter)
    insertTradePost(authorId, "MP121 젖병소독기 나눔 " + shortTag, "MP121 나눔 본문", "GIVEAWAY", 0);

    // Post 3: Completed and soft-deleted post (hidden in TRADE-06, minimal context in TRADE-07)
    deletedPostTitle = "MP121 삭제된 아기띠 " + shortTag;
    deletedPostBodySecret = "MP121_NEVER_EXPOSE_DELETED_BODY_" + shortTag;
    long deletedPostId =
        insertTradePost(authorId, deletedPostTitle, deletedPostBodySecret, "USED", 35000);
    long convDeleted = insertConversation(deletedPostId, partnerAId);
    TradeReservationConfirmResult completedConfirm =
        tradeReservationService.confirmReservation(
            author, Long.toString(deletedPostId), confirmRequest(Long.toString(convDeleted), null));
    deletedCompletedReservationId = Long.parseLong(completedConfirm.response().reservation().id());
    tradeReservationService.cancelReservation(author, Long.toString(deletedCompletedReservationId));
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    jdbc.update("UPDATE trade_posts SET deleted_at = ? WHERE id = ?", now, deletedPostId);
  }

  @AfterAll
  void tearDownOwnedFixtures() {
    for (Long postId : createdPostIds) {
      jdbc.update(
          "DELETE m FROM messages m INNER JOIN conversations c ON c.id = m.conversation_id WHERE c.post_id = ?",
          postId);
      jdbc.update("DELETE FROM conversations WHERE post_id = ?", postId);
      jdbc.update("DELETE FROM trade_reservations WHERE post_id = ?", postId);
      jdbc.update("DELETE FROM trade_posts WHERE id = ?", postId);
    }
    for (Long memberId : createdMemberIds) {
      jdbc.update("DELETE FROM member_roles WHERE member_id = ?", memberId);
      jdbc.update("DELETE FROM members WHERE id = ?", memberId);
    }
    for (int i = createdRegionIds.size() - 1; i >= 0; i--) {
      jdbc.update("DELETE FROM regions WHERE id = ?", createdRegionIds.get(i));
    }
    for (int i = createdCategoryIds.size() - 1; i >= 0; i--) {
      jdbc.update("DELETE FROM categories WHERE id = ?", createdCategoryIds.get(i));
    }

    for (var entry : originalFingerprints.entrySet()) {
      Map<String, String> after = fingerprints(entry.getKey());
      assertThat(after.entrySet().containsAll(entry.getValue().entrySet()))
          .as("Every original row remains unchanged in %s", entry.getKey())
          .isTrue();
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM members WHERE naver_subject LIKE ?", Long.class, tag + "%"))
        .as("No owned members remain after cleanup")
        .isZero();
    System.out.printf(
        "MYPAGE121_MYSQL: %s; original rows preserved in %d tables; owned fixtures remaining=0%n",
        jdbc.queryForObject("SELECT VERSION()", String.class), originalFingerprints.size());
  }

  @Test
  void realBrowserVerifiesRoleMyPageMyPostsMyTradesAndLogoutAgainstMysql() throws Exception {
    Path frontend = Path.of("../frontend").toAbsolutePath().normalize();
    Process browser =
        new ProcessBuilder("node", "e2e/integration/mypage.mysql.mjs")
            .directory(frontend.toFile())
            .redirectErrorStream(true)
            .start();
    var output =
        new FutureTask<Void>(() -> {
          try (var reader = browser.inputReader()) {
            reader.lines().forEach(System.out::println);
          }
          return null;
        });
    Thread.startVirtualThread(output);
    try {
      Map<String, Object> fixture = new LinkedHashMap<>();
      fixture.put("port", httpPort);
      fixture.put("author", browserIdentity(authorId));
      fixture.put("partnerB", browserIdentity(partnerBId));
      fixture.put("seller", browserIdentity(sellerId));
      fixture.put("admin", browserIdentity(adminId));
      fixture.put("authorNickname", authorNickname);
      fixture.put("partnerANickname", partnerANickname);
      fixture.put("partnerBNickname", partnerBNickname);
      fixture.put("reservedPostId", Long.toString(reservedPostId));
      fixture.put("reservedPostTitle", reservedPostTitle);
      fixture.put("deletedPostTitle", deletedPostTitle);
      fixture.put("deletedPostBodySecret", deletedPostBodySecret);
      fixture.put("cancelledReservationId", Long.toString(cancelledReservationId));
      fixture.put("reReservedReservationId", Long.toString(reReservedReservationId));
      fixture.put("deletedCompletedReservationId", Long.toString(deletedCompletedReservationId));

      try (var input = browser.getOutputStream()) {
        input.write(new ObjectMapper().writeValueAsBytes(fixture));
      }
      assertThat(browser.waitFor(180, TimeUnit.SECONDS)).as("Real browser completed").isTrue();
      output.get(15, TimeUnit.SECONDS);
      assertThat(browser.exitValue()).as("Real HTTP browser scenarios passed").isZero();
    } finally {
      browser.descendants().forEach(ProcessHandle::destroyForcibly);
      if (browser.isAlive()) {
        browser.destroyForcibly();
      }
      assertThat(browser.waitFor(15, TimeUnit.SECONDS)).as("Browser process stopped").isTrue();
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

  private Map<String, String> browserIdentity(long memberId) {
    String auth = jwt.issue(memberId);
    return Map.of("auth", auth, "csrf", csrf.issue(auth));
  }

  private Map<String, String> fingerprints(String table) {
    List<String> pkCols =
        jdbc.queryForList(
            "SELECT COLUMN_NAME FROM information_schema.KEY_COLUMN_USAGE "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND CONSTRAINT_NAME = 'PRIMARY' "
                + "ORDER BY ORDINAL_POSITION",
            String.class,
            table);
    List<String> allCols =
        jdbc.queryForList(
            "SELECT COLUMN_NAME FROM information_schema.COLUMNS "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION",
            String.class,
            table);
    String pkExpr =
        pkCols.stream()
            .map(c -> "CAST(`" + c + "` AS CHAR)")
            .reduce((a, b) -> a + ", ':', " + b)
            .map(s -> "CONCAT(" + s + ")")
            .orElse("'row'");
    String rowExpr =
        allCols.stream()
            .map(c -> "COALESCE(CAST(`" + c + "` AS CHAR), '<NULL>')")
            .reduce((a, b) -> a + ", '|', " + b)
            .map(s -> "SHA2(CONCAT(" + s + "), 256)")
            .orElse("''");
    Map<String, String> map = new LinkedHashMap<>();
    jdbc.query(
        "SELECT " + pkExpr + " AS pk, " + rowExpr + " AS fp FROM `" + table + "`",
        rs -> {
          map.put(rs.getString("pk"), rs.getString("fp"));
        });
    return map;
  }

  private long insertCategory(Long parentId, String code, String name) {
    KeyHolder kh = new GeneratedKeyHolder();
    jdbc.update(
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
    jdbc.update(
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
    jdbc.update(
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
    jdbc.update("INSERT INTO member_roles (member_id, role_code) VALUES (?, ?)", id, roleCode);
    return id;
  }

  private long insertTradePost(
      long ownerId, String title, String body, String tradeType, int price) {
    KeyHolder kh = new GeneratedKeyHolder();
    jdbc.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO trade_posts (
                    author_id, category_id, region_id, trade_type, title, body, price, meeting_place, status
                  ) VALUES (?, ?, ?, ?, ?, ?, ?, '테스트역', 'AVAILABLE')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setLong(1, ownerId);
          ps.setLong(2, leafCategoryId);
          ps.setLong(3, regionId);
          ps.setString(4, tradeType);
          ps.setString(5, title);
          ps.setString(6, body);
          ps.setInt(7, price);
          return ps;
        },
        kh);
    long id = kh.getKey().longValue();
    createdPostIds.add(id);
    return id;
  }

  private long insertConversation(long postId, long requesterId) {
    KeyHolder kh = new GeneratedKeyHolder();
    jdbc.update(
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
    jdbc.update(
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
    jdbc.update(
        "UPDATE conversations SET last_sequence = ?, last_message_at = ?, updated_at = ? WHERE id = ?",
        seqNo,
        now,
        now,
        conversationId);
  }
}
