package com.ssafy.market.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.SignedCsrfService;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

/** Opt-in real HTTP/MySQL/browser + external postcode checks. Synthetic rows only. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "app.order.expiration.enabled=false", "app.payment.recovery.enabled=false",
      "app.batch.ticketing-log.enabled=false", "app.security.allowed-origins=http://127.0.0.1:5189"
    })
@ActiveProfiles("db")
@EnabledIfSystemProperty(named = "profile141.mysql.write", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MemberProfileMySqlE2eIT {
  @Autowired JdbcTemplate jdbc;
  @Autowired MemberJwtService jwt;
  @Autowired SignedCsrfService csrf;

  @Value("${local.server.port}")
  int port;

  @Value("${app.security.jwt.signing-key}")
  String signingKey;

  private final String tag = "p141" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
  private final Map<String, List<Long>> created = new LinkedHashMap<>();
  private final Map<String, Map<Long, String>> original = new LinkedHashMap<>();
  private final List<String> tables =
      List.of(
          "members",
          "member_roles",
          "categories",
          "regions",
          "trade_posts",
          "conversations",
          "messages");
  private long author, partner, seller, post, conversation, initialRegion;

  @BeforeAll
  void seed() {
    assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("wiggle_market");
    for (String table : tables) original.put(table, fingerprints(table));
    long catParent =
        insert(
            "categories",
            "INSERT INTO categories(code,name) VALUES (?, 'QA141 parent')",
            tag + "p");
    long category =
        insert(
            "categories",
            "INSERT INTO categories(parent_id,code,name) VALUES (?, ?, 'QA141 category')",
            catParent,
            tag + "c");
    long sido =
        insert(
            "regions",
            "INSERT INTO regions(code,name,level) VALUES (?, 'QA141시', 'SIDO')",
            tag + "s");
    initialRegion =
        insert(
            "regions",
            "INSERT INTO regions(parent_id,code,name,level) VALUES (?, ?, 'QA141구', 'SIGUNGU')",
            sido,
            tag + "g");
    long seoul = ensureRegion(null, "11", "서울특별시", "SIDO");
    long gangnam = ensureRegion(seoul, "11680", "강남구", "SIGUNGU");
    ensureRegion(gangnam, "1168010100", "역삼동", "DONG");
    author = member("MEMBER", 1, null);
    partner = member("MEMBER", 2, "https://ssl.pstatic.net/static/pwe/address/img_profile.png");
    seller = member("SELLER", 3, null);
    post =
        insert(
            "trade_posts",
            "INSERT INTO trade_posts(author_id,category_id,region_id,trade_type,title,body,price,status) VALUES (?,?,?,'USED','QA141 owned post','QA141 test body',100,'AVAILABLE')",
            author,
            category,
            initialRegion);
    conversation =
        insert(
            "conversations",
            "INSERT INTO conversations(post_id,requester_id) VALUES (?,?)",
            post,
            partner);
  }

  @Test
  void browserValidatesProfileCookiesMysqlAndExternalIntegrations() throws Exception {
    Path frontend = Path.of("../frontend").toAbsolutePath().normalize();
    Process browser =
        new ProcessBuilder("node", "e2e/integration/member-profile.mysql.mjs")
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
      fixture.put("port", port);
      fixture.put("author", identity(jwt.issue(author)));
      fixture.put("partner", identity(jwt.issue(partner)));
      fixture.put("seller", identity(jwt.issue(seller)));
      var oldClock = Clock.fixed(Instant.now().minusSeconds(13 * 3600), ZoneOffset.UTC);
      fixture.put("expired", identity(new MemberJwtService(signingKey, oldClock).issue(author)));
      fixture.put("authorNickname", tag + "1");
      fixture.put("partnerNickname", tag + "2");
      fixture.put("newNickname", "수정" + tag);
      fixture.put("raceNickname", "경합" + tag);
      fixture.put("conversationId", Long.toString(conversation));
      fixture.put("postId", Long.toString(post));
      try (var input = browser.getOutputStream()) {
        input.write(new ObjectMapper().writeValueAsBytes(fixture));
      }
      assertThat(browser.waitFor(240, TimeUnit.SECONDS)).as("Real browser completed").isTrue();
      output.get(15, TimeUnit.SECONDS);
      assertThat(jdbc.queryForObject("SELECT region FROM members WHERE id=?", String.class, author))
          .isEqualTo("역삼동");
      assertThat(
              jdbc.queryForObject("SELECT region_id FROM trade_posts WHERE id=?", Long.class, post))
          .isEqualTo(initialRegion);
      System.out.println("PROFILE141_DB: member region persisted; original post region unchanged");
      assertThat(browser.exitValue()).as("Real HTTP/browser scenarios passed").isZero();
    } finally {
      browser.descendants().forEach(ProcessHandle::destroyForcibly);
      if (browser.isAlive()) browser.destroyForcibly();
      assertThat(browser.waitFor(15, TimeUnit.SECONDS)).isTrue();
    }
  }

  private Map<String, String> identity(String auth) {
    return Map.of("auth", auth, "csrf", csrf.issue(auth));
  }

  private long member(String role, int index, String photo) {
    String phone =
        "099" + String.format("%08d", (Integer.toUnsignedLong(tag.hashCode()) % 90000000) + index);
    long id =
        insert(
            "members",
            "INSERT INTO members(naver_subject,name,email,phone,nickname,region,profile_image_url) VALUES (?, 'QA141 synthetic', ?, ?, ?, 'QA141구', ?)",
            tag + index,
            tag + index + "@tests.invalid",
            phone,
            tag + index,
            photo);
    jdbc.update("INSERT INTO member_roles(member_id,role_code) VALUES (?,?)", id, role);
    return id;
  }

  private long ensureRegion(Long parent, String code, String name, String level) {
    List<Long> ids =
        jdbc.queryForList(
            "SELECT id FROM regions WHERE code=? AND level=? AND name=?",
            Long.class,
            code,
            level,
            name);
    if (!ids.isEmpty()) return ids.getFirst();
    return insert(
        "regions",
        "INSERT INTO regions(parent_id,code,name,level) VALUES (?,?,?,?)",
        parent,
        code,
        name,
        level);
  }

  private long insert(String table, String sql, Object... args) {
    var key = new GeneratedKeyHolder();
    jdbc.update(
        con -> {
          PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
          for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
          return ps;
        },
        key);
    long id = key.getKey().longValue();
    created.computeIfAbsent(table, ignored -> new ArrayList<>()).add(id);
    return id;
  }

  @AfterAll
  void cleanup() {
    for (long id : created.getOrDefault("trade_posts", List.of())) {
      jdbc.update(
          "DELETE m FROM messages m JOIN conversations c ON c.id=m.conversation_id WHERE c.post_id=?",
          id);
      jdbc.update("DELETE FROM conversations WHERE post_id=?", id);
      jdbc.update("DELETE FROM trade_posts WHERE id=?", id);
    }
    for (long id : created.getOrDefault("members", List.of())) {
      jdbc.update("DELETE FROM member_roles WHERE member_id=?", id);
      jdbc.update("DELETE FROM members WHERE id=?", id);
    }
    for (String table : List.of("regions", "categories")) {
      List<Long> ids = created.getOrDefault(table, List.of());
      for (int i = ids.size() - 1; i >= 0; i--)
        jdbc.update("DELETE FROM " + table + " WHERE id=?", ids.get(i));
    }
    for (var entry : created.entrySet()) {
      for (long id : entry.getValue())
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM " + entry.getKey() + " WHERE id=?", Integer.class, id))
            .isZero();
    }
    for (String table : original.keySet()) {
      assertThat(fingerprints(table).entrySet().containsAll(original.get(table).entrySet()))
          .as("Existing rows preserved: %s", table)
          .isTrue();
    }
    System.out.println(
        "PROFILE141_DB: pre-existing rows preserved in 7 tables; owned fixtures remaining=0");
  }

  private Map<Long, String> fingerprints(String table) {
    List<String> columns =
        jdbc.queryForList(
            "SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? ORDER BY ORDINAL_POSITION",
            String.class,
            table);
    String pk = table.equals("member_roles") ? "member_id" : "id";
    String expr =
        columns.stream()
            .map(c -> "COALESCE(CAST(`" + c + "` AS CHAR),'<NULL>')")
            .reduce((a, b) -> a + ", '|', " + b)
            .orElse("''");
    Map<Long, String> result = new LinkedHashMap<>();
    jdbc.query(
        "SELECT " + pk + ",SHA2(CONCAT(" + expr + "),256) FROM " + table,
        rs -> {
          result.put(rs.getLong(1), rs.getString(2));
        });
    return result;
  }
}
