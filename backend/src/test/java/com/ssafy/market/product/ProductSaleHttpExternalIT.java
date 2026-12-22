package com.ssafy.market.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.product.dto.request.ProductRegistrationInput;
import com.ssafy.market.product.dto.request.ProductSaleRegisterRequest;
import com.ssafy.market.product.dto.request.ProductSaleReplaceRequest;
import com.ssafy.market.product.dto.request.SaleRegistrationInput;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Opt-in: real embedded HTTP server + real MySQL + real Safety Korea certification/recall calls.
 * Synthetic rows only; every owned row is removed afterwards. Login (Naver OAuth) is not exercised:
 * the session cookie is issued by the application's own token services for a synthetic member.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "app.security.pii.require-key-on-startup=true",
      "app.security.pii.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.order.expiration.enabled=false"
    })
@ActiveProfiles("db")
@EnabledIfSystemProperty(named = "product152.http.write", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ProductSaleHttpExternalIT {
  private static final String ORIGIN = "http://127.0.0.1:5173";
  private final String tag = "p152h-" + UUID.randomUUID();
  private final String certNumber = System.getProperty("product152.cert", "CB061R7842-3002");
  private final String modelName = System.getProperty("product152.model", "짱구유치원 5종 머리");
  private final Map<String, List<Long>> created = new java.util.LinkedHashMap<>();
  @LocalServerPort int port;
  @Autowired JdbcTemplate jdbc;
  @Autowired JsonMapper json;
  @Autowired MemberJwtService jwt;
  @Autowired SignedCsrfService csrf;
  private final HttpClient http = HttpClient.newHttpClient();
  private long category, seller, buyer, gallery1, gallery2, body1, body2;
  private String sellerToken, buyerToken;
  private String productId, saleId;
  private Instant base;

  @BeforeAll
  void seed() {
    assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("wiggle_market");
    base = Instant.now().truncatedTo(ChronoUnit.MICROS);
    long parent =
        insert(
            "categories",
            "INSERT INTO categories(code,name) VALUES (?, 'P152H parent')",
            tag + "p");
    category =
        insert(
            "categories",
            "INSERT INTO categories(parent_id,code,name) VALUES (?, ?, 'P152H category')",
            parent,
            tag + "c");
    jdbc.update(
        """
        INSERT INTO category_certification_types(category_id,certification_type,number_required,
          lookup_supported,allow_cert_empty,allow_unsupported,match_required,guidance)
        VALUES (?, 'SAFETY_CONFIRMATION',1,1,1,0,0,'P152H policy')
        """,
        category);
    for (String field : List.of("name", "quality_assurance")) {
      insert(
          "category_product_fields",
          """
          INSERT INTO category_product_fields(category_id,field_key,label,value_type,required,
            source_field,validation_json,display_order) VALUES (?,?,?,'TEXT',1,?,'{}',0)
          """,
          category,
          field,
          field,
          field);
    }
    insert(
        "category_notice_fields",
        """
        INSERT INTO category_notice_fields(category_id,notice_group_code,field_key,label,value_type,
          required,validation_json,display_order) VALUES (?,'P152H_TEST','origin','Test origin','TEXT',1,'{}',0)
        """,
        category);
    seller = member("SELLER", 1);
    buyer = member("MEMBER", 2);
    jdbc.update(
        """
        INSERT INTO seller_profiles(member_id,legal_name,postal_code,road_address_enc,
          display_name,introduction,customer_phone)
        VALUES (?,'P152H synthetic seller','00000','P152H placeholder',
          'P152H test store','P152H synthetic only','09900000000')
        """,
        seller);
    gallery1 = file("PRODUCT_GALLERY");
    gallery2 = file("PRODUCT_GALLERY");
    body1 = file("PRODUCT_BODY");
    body2 = file("PRODUCT_BODY");
    sellerToken = jwt.issue(seller);
    buyerToken = jwt.issue(buyer);
  }

  @AfterAll
  void clean() {
    if (seller != 0) {
      for (long id :
          jdbc.queryForList("SELECT id FROM sales WHERE seller_id=?", Long.class, seller)) {
        jdbc.update("DELETE FROM order_reservations WHERE sale_id=?", id);
        jdbc.update("DELETE FROM sale_member_usage WHERE sale_id=?", id);
        jdbc.update("DELETE FROM sales WHERE id=? AND seller_id=?", id, seller);
      }
      for (long id :
          jdbc.queryForList("SELECT id FROM products WHERE seller_id=?", Long.class, seller)) {
        jdbc.update("DELETE FROM product_images WHERE product_id=?", id);
        jdbc.update("DELETE FROM product_description_images WHERE product_id=?", id);
        jdbc.update("DELETE FROM product_checks WHERE product_id=?", id);
        jdbc.update("DELETE FROM products WHERE id=? AND seller_id=?", id, seller);
      }
    }
    for (long id : created.getOrDefault("files", List.of()))
      jdbc.update("DELETE FROM files WHERE id=?", id);
    for (long id : created.getOrDefault("members", List.of())) {
      jdbc.update("DELETE FROM seller_profiles WHERE member_id=?", id);
      jdbc.update("DELETE FROM member_roles WHERE member_id=?", id);
      jdbc.update("DELETE FROM members WHERE id=?", id);
    }
    if (category != 0) {
      jdbc.update("DELETE FROM category_product_fields WHERE category_id=?", category);
      jdbc.update("DELETE FROM category_notice_fields WHERE category_id=?", category);
      jdbc.update("DELETE FROM category_certification_types WHERE category_id=?", category);
    }
    List<Long> categories = created.getOrDefault("categories", List.of());
    for (int i = categories.size() - 1; i >= 0; i--)
      jdbc.update("DELETE FROM categories WHERE id=?", categories.get(i));
    for (var entry : created.entrySet())
      for (long id : entry.getValue())
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM `" + entry.getKey() + "` WHERE id=?", Long.class, id))
            .as("owned fixture removed from %s", entry.getKey())
            .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM members WHERE naver_subject LIKE ?", Long.class, tag + "%"))
        .isZero();
    System.out.println("PRODUCT152_HTTP: owned fixtures remaining=0");
  }

  @Test
  @Order(1)
  void rejectsUnauthenticatedAndWrongRoleOverRealHttp() throws Exception {
    assertThat(send("POST", "/seller/product-checks", null, checkBody()).statusCode())
        .isEqualTo(401);
    assertThat(send("POST", "/seller/product-checks", buyerToken, checkBody()).statusCode())
        .isEqualTo(403);
    var noCsrf =
        http.send(
            HttpRequest.newBuilder(uri("/seller/product-checks"))
                .header("Content-Type", "application/json")
                .header("Origin", ORIGIN)
                .header("Cookie", "wm_auth=" + sellerToken)
                .POST(HttpRequest.BodyPublishers.ofString(checkBody()))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(noCsrf.statusCode()).isEqualTo(403);
  }

  @Test
  @Order(2)
  void callsRealCertificationAndRecallApisThroughProductCheck() throws Exception {
    var res = send("POST", "/seller/product-checks", sellerToken, checkBody());
    System.out.println("PRODUCT152_HTTP check status=" + res.statusCode());
    assertThat(res.statusCode()).isEqualTo(200);
    JsonNode body = unwrap(res.body());
    for (JsonNode check : body.path("checks")) {
      System.out.println(
          "PRODUCT152_HTTP check kind="
              + check.path("check_kind").asString()
              + " status="
              + check.path("result_status").asString()
              + " match="
              + check.path("match_status").asString());
    }
    System.out.println("PRODUCT152_HTTP blocking=" + body.path("blocking_codes"));
    // A real answer, not a lookup error, proves the external API was reached.
    assertThat(body.path("blocking_codes").toString()).doesNotContain("LOOKUP_ERROR");
    assertThat(body.path("checks").size()).isEqualTo(2);
  }

  @Test
  @Order(3)
  void registersAndReplacesWithVersionConflictOverRealHttp() throws Exception {
    var created201 =
        send(
            "POST",
            "/seller/sales",
            sellerToken,
            json.writeValueAsString(
                new ProductSaleRegisterRequest(
                    input("Original", gallery1, body1), saleInput(100, base.plusSeconds(3600)))));
    System.out.println("PRODUCT152_HTTP register status=" + created201.statusCode());
    assertThat(created201.statusCode()).isEqualTo(201);
    JsonNode reg = unwrap(created201.body());
    productId = reg.path("product_id").asString();
    saleId = reg.path("id").asString();
    assertThat(reg.path("product_version").asInt()).isEqualTo(1);
    assertThat(reg.path("sale_version").asInt()).isEqualTo(1);

    var ok = send("PUT", "/seller/sales/" + saleId, sellerToken, replaceBody("Changed", 1, 1));
    System.out.println("PRODUCT152_HTTP replace status=" + ok.statusCode());
    assertThat(ok.statusCode()).isEqualTo(200);
    JsonNode replaced = unwrap(ok.body());
    assertThat(replaced.path("product_version").asInt()).isEqualTo(2);
    assertThat(replaced.path("sale_version").asInt()).isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT name FROM products WHERE id=?", String.class, Long.parseLong(productId)))
        .isEqualTo("Changed");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM product_checks WHERE product_id=?",
                Integer.class,
                Long.parseLong(productId)))
        .isEqualTo(2);

    var stale = send("PUT", "/seller/sales/" + saleId, sellerToken, replaceBody("Stale", 1, 1));
    System.out.println(
        "PRODUCT152_HTTP stale status=" + stale.statusCode() + " body=" + stale.body());
    assertThat(stale.statusCode()).isEqualTo(409);
    assertThat(
            jdbc.queryForObject(
                "SELECT name FROM products WHERE id=?", String.class, Long.parseLong(productId)))
        .isEqualTo("Changed");
    assertThat(
            jdbc.queryForObject(
                "SELECT version FROM sales WHERE id=?", Integer.class, Long.parseLong(saleId)))
        .isEqualTo(2);

    var other = send("PUT", "/seller/sales/" + saleId, buyerToken, replaceBody("Other", 2, 2));
    assertThat(other.statusCode()).isEqualTo(403);
  }

  private String replaceBody(String name, int pv, int sv) {
    return json.writeValueAsString(
        new ProductSaleReplaceRequest(
            input(name, gallery2, body2), saleInput(200, base.plusSeconds(7200)), pv, sv));
  }

  private String checkBody() {
    return json.writeValueAsString(
        Map.of(
            "category_id",
            String.valueOf(category),
            "name",
            "P152H check",
            "model_name",
            modelName,
            "manufacturer",
            "Test manufacturer",
            "certification_type",
            "SAFETY_CONFIRMATION",
            "certification_number",
            certNumber));
  }

  private ProductRegistrationInput input(String name, long gallery, long body) {
    return new ProductRegistrationInput(
        String.valueOf(category),
        name,
        modelName,
        null,
        "P152-SKU",
        "Test brand",
        "Test manufacturer",
        null,
        null,
        Map.of(),
        Map.of("origin", "P152H origin"),
        "Synthetic quality guarantee",
        json.readTree(
            "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"Synthetic description\"}]},{\"type\":\"image\",\"attrs\":{\"file_id\":\""
                + body
                + "\"}}]}"),
        "SAFETY_CONFIRMATION",
        certNumber,
        List.of(String.valueOf(gallery)));
  }

  private SaleRegistrationInput saleInput(long price, Instant start) {
    return new SaleRegistrationInput(
        price,
        10,
        2,
        start.toString(),
        base.plusSeconds(14400).toString(),
        0L,
        "Synthetic dispatch notice");
  }

  private JsonNode unwrap(String body) {
    JsonNode root = json.readTree(body);
    return root.has("data") ? root.get("data") : root;
  }

  private URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + "/api/v1" + path);
  }

  private HttpResponse<String> send(String method, String path, String token, String body)
      throws Exception {
    var builder =
        HttpRequest.newBuilder(uri(path))
            .header("Content-Type", "application/json")
            .header("Origin", ORIGIN)
            .method(method, HttpRequest.BodyPublishers.ofString(body));
    if (token != null) {
      String token2 = csrf.issue(token);
      builder
          .header("Cookie", "wm_auth=" + token + "; wm_csrf=" + token2)
          .header("X-CSRF-Token", token2);
    }
    return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private long member(String role, int serial) {
    String digits = UUID.randomUUID().toString().replaceAll("[^0-9]", "");
    long id =
        insert(
            "members",
            "INSERT INTO members(naver_subject,name,email,phone,nickname,region) VALUES (?,'P152H synthetic member',?,?,?,'P152H test region')",
            tag + serial,
            tag + serial + "@example.invalid",
            "099" + (digits + "00000000").substring(0, 8),
            "p152h" + tag.substring(6, 15) + serial);
    jdbc.update("INSERT INTO member_roles(member_id,role_code) VALUES (?,?)", id, role);
    return id;
  }

  private long file(String purpose) {
    return insert(
        "files",
        "INSERT INTO files(owner_id,purpose,storage_key,mime_type,byte_size) VALUES (?,?,?,'image/png',100)",
        seller,
        purpose,
        tag + "/" + UUID.randomUUID());
  }

  private long insert(String table, String sql, Object... args) {
    var key = new GeneratedKeyHolder();
    jdbc.update(
        connection -> {
          PreparedStatement statement =
              connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
          for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
          return statement;
        },
        key);
    long id = Objects.requireNonNull(key.getKey()).longValue();
    created.computeIfAbsent(table, ignored -> new ArrayList<>()).add(id);
    return id;
  }
}
