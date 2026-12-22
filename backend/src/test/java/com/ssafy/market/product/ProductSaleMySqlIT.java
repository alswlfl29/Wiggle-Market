package com.ssafy.market.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.ErrorCode;
import com.ssafy.market.order.dto.request.CreateOrderRequest;
import com.ssafy.market.order.dto.request.OrderAddressRequest;
import com.ssafy.market.order.service.OrderService;
import com.ssafy.market.product.dto.request.ProductRegistrationInput;
import com.ssafy.market.product.dto.request.ProductSaleRegisterRequest;
import com.ssafy.market.product.dto.request.ProductSaleReplaceRequest;
import com.ssafy.market.product.dto.request.SaleRegistrationInput;
import com.ssafy.market.product.dto.response.ProductCertificationCheckResponse;
import com.ssafy.market.product.dto.response.ProductCheckAssessmentResponse;
import com.ssafy.market.product.dto.response.ProductCheckInputsResponse;
import com.ssafy.market.product.dto.response.ProductRecallCheckResponse;
import com.ssafy.market.product.dto.response.ProductRecallScopeCheckResponse;
import com.ssafy.market.product.dto.response.SellerSaleRegistrationResponse;
import com.ssafy.market.product.error.ProductErrorCode;
import com.ssafy.market.product.service.ProductCheckService;
import com.ssafy.market.product.service.ProductSaleRegistrationService;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Opt-in real MySQL services/transactions, synthetic rows only. External checks use a stub. */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=true",
      "app.security.pii.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.order.expiration.enabled=false"
    })
@ActiveProfiles("db")
@EnabledIfSystemProperty(named = "product152.mysql.write", matches = "true")
@Import(ProductSaleMySqlIT.ProbeConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class ProductSaleMySqlIT {
  private static final List<String> TABLES =
      List.of(
          "categories",
          "category_product_fields",
          "category_notice_fields",
          "category_certification_types",
          "members",
          "member_roles",
          "seller_profiles",
          "files",
          "products",
          "sales",
          "product_images",
          "product_description_images",
          "product_checks",
          "sale_member_usage",
          "order_reservations",
          "orders",
          "payment_operations");
  private static final String MAPPER = "com.ssafy.market.product.mapper.ProductRegistrationMapper.";
  @Autowired private ProductSaleRegistrationService service;
  @Autowired private OrderService orders;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PlatformTransactionManager manager;
  @Autowired private JsonMapper json;
  @Autowired private WriteProbe probe;
  @MockitoBean private ProductCheckService checks;
  @MockitoBean private Clock clock;
  private final Map<String, List<Long>> created = new LinkedHashMap<>();
  private final Map<String, Map<String, String>> originals = new LinkedHashMap<>();
  private final AtomicReference<Instant> time = new AtomicReference<>();
  private final List<ExecutorService> pools = new ArrayList<>();
  private String mysqlVersion;
  private final String tag = "p152-" + UUID.randomUUID();
  private volatile Runnable inspection = () -> {};
  private long category, seller, buyer, product, sale, gallery1, gallery2, body1, body2;
  private Instant base;

  @BeforeAll
  void seedOnlyOwnedBaseRows() {
    assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("wiggle_market");
    mysqlVersion = jdbc.queryForObject("SELECT VERSION()", String.class);
    for (String table : TABLES) originals.put(table, fingerprints(table, "", new Object[0]));
    tx().executeWithoutResult(status -> {
      long parent =
          insert(
              "categories",
              "INSERT INTO categories(code,name) VALUES (?, 'P152 test parent')",
              tag + "p");
      category =
          insert(
              "categories",
              "INSERT INTO categories(parent_id,code,name) VALUES (?, ?, 'P152 test category')",
              parent,
              tag + "c");
      jdbc.update(
          """
          INSERT INTO category_certification_types(category_id,certification_type,number_required,
            lookup_supported,allow_cert_empty,allow_unsupported,match_required,guidance)
          VALUES (?, 'SAFETY_CONFIRMATION',1,1,0,0,0,'P152 test policy')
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
            required,validation_json,display_order) VALUES (?,'P152_TEST','origin','Test origin','TEXT',1,'{}',0)
          """,
          category);
      seller = member("SELLER", 1);
      buyer = member("MEMBER", 2);
      jdbc.update(
          """
          INSERT INTO seller_profiles(member_id,legal_name,postal_code,road_address_enc,
            display_name,introduction,customer_phone)
          VALUES (?,'P152 synthetic seller','00000','P152 synthetic placeholder',
            'P152 test store','P152 synthetic only','09900000000')
          """,
          seller);
    });
  }

  @BeforeEach
  void seedNewProductSaleAndFiles() {
    probe.after = id -> {};
    inspection = () -> {};
    base = Instant.now().truncatedTo(ChronoUnit.MICROS);
    time.set(base);
    when(clock.instant()).thenAnswer(inv -> time.get());
    when(clock.getZone()).thenReturn(ZoneOffset.UTC);
    when(checks.assessValidated(any(), any(), any(), any(), any(), any(), any()))
        .thenAnswer(inv -> {
          inspection.run();
          return passing(
              inv.getArgument(2),
              inv.getArgument(3),
              inv.getArgument(4),
              inv.getArgument(5),
              inv.getArgument(6));
        });
    gallery1 = file("PRODUCT_GALLERY");
    gallery2 = file("PRODUCT_GALLERY");
    body1 = file("PRODUCT_BODY");
    body2 = file("PRODUCT_BODY");
    var registered =
        service.register(
            seller,
            new ProductSaleRegisterRequest(
                input("Original", gallery1, body1), saleInput(100, base.plusSeconds(3600))));
    product = Long.parseLong(registered.productId());
    sale = Long.parseLong(registered.id());
    created.computeIfAbsent("products", ignored -> new ArrayList<>()).add(product);
    created.computeIfAbsent("sales", ignored -> new ArrayList<>()).add(sale);
  }

  @AfterEach
  void clearHooks() {
    inspection = () -> {};
    probe.after = id -> {};
  }

  @AfterAll
  void cleanOnlyOwnedRowsAndVerifyPreservation() throws InterruptedException {
    // Never delete fixtures while a test writer could still commit to them.
    for (ExecutorService pool : pools) {
      pool.shutdownNow();
      assertThat(pool.awaitTermination(20, TimeUnit.SECONDS))
          .as("All fixture writers stopped before final cleanup")
          .isTrue();
    }
    probe.after = id -> {};
    // The synthetic seller boundary also catches a partially completed fixture setup.
    tx().executeWithoutResult(status -> {
      if (seller != 0) {
        List<Long> sales =
            jdbc.queryForList("SELECT id FROM sales WHERE seller_id=?", Long.class, seller);
        List<Long> products =
            jdbc.queryForList("SELECT id FROM products WHERE seller_id=?", Long.class, seller);
        for (long id : sales) {
          jdbc.update(
              "DELETE p FROM payment_operations p JOIN orders o ON o.id=p.order_id WHERE o.sale_id=?",
              id);
          jdbc.update("DELETE FROM orders WHERE sale_id=?", id);
          jdbc.update("DELETE FROM order_reservations WHERE sale_id=?", id);
          jdbc.update("DELETE FROM sale_member_usage WHERE sale_id=?", id);
          jdbc.update("DELETE FROM sales WHERE id=? AND seller_id=?", id, seller);
        }
        for (long id : products) {
          jdbc.update("DELETE FROM product_images WHERE product_id=?", id);
          jdbc.update("DELETE FROM product_description_images WHERE product_id=?", id);
          jdbc.update("DELETE FROM product_checks WHERE product_id=?", id);
          jdbc.update("DELETE FROM products WHERE id=? AND seller_id=?", id, seller);
        }
      }
      for (long id : ids("files")) jdbc.update("DELETE FROM files WHERE id=?", id);
      for (long id : ids("members")) {
        jdbc.update("DELETE FROM seller_profiles WHERE member_id=?", id);
        jdbc.update("DELETE FROM member_roles WHERE member_id=?", id);
        jdbc.update("DELETE FROM members WHERE id=?", id);
      }
      if (category != 0) {
        jdbc.update("DELETE FROM category_product_fields WHERE category_id=?", category);
        jdbc.update("DELETE FROM category_notice_fields WHERE category_id=?", category);
        jdbc.update("DELETE FROM category_certification_types WHERE category_id=?", category);
      }
      List<Long> categories = ids("categories");
      for (int i = categories.size() - 1; i >= 0; i--)
        jdbc.update("DELETE FROM categories WHERE id=?", categories.get(i));
    });
    for (var entry : originals.entrySet()) {
      var after = fingerprints(entry.getKey(), "", new Object[0]);
      assertThat(after.entrySet().containsAll(entry.getValue().entrySet()))
          .as(
              "Original rows unchanged in %s (concurrent external changes also fail this check)",
              entry.getKey())
          .isTrue();
    }
    for (var entry : created.entrySet())
      for (long id : entry.getValue()) {
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM " + quote(entry.getKey()) + " WHERE id=?",
                    Long.class,
                    id))
            .as("Owned fixture removed from %s", entry.getKey())
            .isZero();
      }
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM members WHERE naver_subject LIKE ?", Long.class, tag + "%"))
        .isZero();
    System.out.printf(
        "PRODUCT152_MYSQL: MySQL %s; original rows preserved in %d tables; owned fixtures remaining=0%n",
        mysqlVersion, TABLES.size());
  }

  @Test
  void commitsProductSaleImagesChecksAndVersionsTogether() {
    var response = replace("Changed", 1, 1);
    assertThat(response.productVersion()).isEqualTo(2);
    assertThat(response.saleVersion()).isEqualTo(2);
    assertThat(jdbc.queryForObject("SELECT name FROM products WHERE id=?", String.class, product))
        .isEqualTo("Changed");
    assertThat(jdbc.queryForObject("SELECT title FROM sales WHERE id=?", String.class, sale))
        .isEqualTo("Changed");
    assertThat(
            jdbc.queryForObject("SELECT version FROM products WHERE id=?", Integer.class, product))
        .isEqualTo(2);
    assertThat(jdbc.queryForObject("SELECT version FROM sales WHERE id=?", Integer.class, sale))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForList(
                "SELECT file_id FROM product_images WHERE product_id=?", Long.class, product))
        .containsExactly(gallery2);
    assertThat(
            jdbc.queryForList(
                "SELECT file_id FROM product_description_images WHERE product_id=?",
                Long.class,
                product))
        .containsExactly(body2);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM product_checks WHERE product_id=?", Integer.class, product))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT JSON_UNQUOTE(JSON_EXTRACT(notice_values,'$.origin')) FROM products WHERE id=?",
                String.class,
                product))
        .isEqualTo("P152 changed origin");
    assertThat(
            jdbc.queryForObject(
                "SELECT JSON_LENGTH(description_doc,'$.content') FROM products WHERE id=?",
                Integer.class,
                product))
        .isEqualTo(2);
  }

  @ParameterizedTest
  @CsvSource({"1,2", "2,1", "1,1"})
  void rejectsEitherStaleVersionWithoutChangingAnyStoredValue(int pv, int sv) {
    replace("Committed", 1, 1);
    var before = snapshot();
    assertCode(() -> replace("Stale", pv, sv), CommonErrorCode.VERSION_CONFLICT);
    assertThat(snapshot()).isEqualTo(before);
  }

  @Test
  void simultaneousEditorsCommitExactlyOneWholeReplacement() throws Exception {
    CountDownLatch inspected = new CountDownLatch(2), release = new CountDownLatch(1);
    inspection =
        () -> {
          inspected.countDown();
          await(release);
        };
    ExecutorService pool = pool(2);
    try {
      Future<Object> first = pool.submit(() -> outcome(() -> replace("First", 1, 1)));
      Future<Object> second = pool.submit(() -> outcome(() -> replace("Second", 1, 1)));
      await(inspected);
      release.countDown();
      List<Object> outcomes =
          List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
      assertThat(outcomes.stream().filter(SellerSaleRegistrationResponse.class::isInstance))
          .hasSize(1);
      assertThat(outcomes.stream().filter(CommonErrorCode.VERSION_CONFLICT::equals)).hasSize(1);
      var winner =
          (SellerSaleRegistrationResponse)
              outcomes.stream()
                  .filter(SellerSaleRegistrationResponse.class::isInstance)
                  .findFirst()
                  .orElseThrow();
      assertThat(jdbc.queryForObject("SELECT name FROM products WHERE id=?", String.class, product))
          .isEqualTo(winner.title());
      assertThat(jdbc.queryForObject("SELECT title FROM sales WHERE id=?", String.class, sale))
          .isEqualTo(winner.title());
      assertThat(
              jdbc.queryForObject(
                  "SELECT version FROM products WHERE id=?", Integer.class, product))
          .isEqualTo(2);
      assertThat(jdbc.queryForObject("SELECT version FROM sales WHERE id=?", Integer.class, sale))
          .isEqualTo(2);
    } finally {
      release.countDown();
      stop(pool);
    }
  }

  @Test
  void refusesStartElapsedDuringExternalInspectionAndPreservesStoredRows() {
    var before = snapshot();
    inspection = () -> time.set(base.plusSeconds(3600));
    assertCode(() -> replace("Too late", 1, 1), ProductErrorCode.SALE_NOT_EDITABLE);
    assertThat(snapshot()).isEqualTo(before);
  }

  @ParameterizedTest
  @CsvSource({"products", "sales"})
  void waitsOnActualRowLockThenRejectsElapsedExistingStart(String table) throws Exception {
    long id = table.equals("products") ? product : sale;
    var before = snapshot();
    CountDownLatch locked = new CountDownLatch(1), release = new CountDownLatch(1);
    ExecutorService pool = pool(2);
    try {
      Future<?> holder =
          pool.submit(() ->
              tx().executeWithoutResult(status -> {
                jdbc.queryForObject(
                    "SELECT id FROM " + quote(table) + " WHERE id=? FOR UPDATE", Long.class, id);
                locked.countDown();
                await(release);
              }));
      await(locked);
      Future<Object> editor = pool.submit(() -> outcome(() -> replace("Delayed", 1, 1)));
      awaitOwnedLockWait(table, id);
      time.set(base.plusSeconds(3600));
      release.countDown();
      holder.get(15, TimeUnit.SECONDS);
      assertThat(editor.get(15, TimeUnit.SECONDS)).isEqualTo(ProductErrorCode.SALE_NOT_EDITABLE);
      assertThat(snapshot()).isEqualTo(before);
    } finally {
      release.countDown();
      stop(pool);
    }
  }

  @Test
  void orderCommitWhileEditorWaitsIsSeenEvenWithZeroAllocationCounters() throws Exception {
    var before = snapshot();
    var originalSaleValues = editableSaleValues();
    AtomicReference<Map<String, Map<String, String>>> orderCommittedState = new AtomicReference<>();
    CountDownLatch inspected = new CountDownLatch(1), inspectRelease = new CountDownLatch(1);
    inspection =
        () -> {
          inspected.countDown();
          await(inspectRelease);
        };
    CountDownLatch saleLocked = new CountDownLatch(1), orderRelease = new CountDownLatch(1);
    ExecutorService pool = pool(2);
    try {
      Future<Object> editor = pool.submit(() -> outcome(() -> replace("Order race", 1, 1)));
      await(inspected);
      Future<?> order =
          pool.submit(() ->
              tx().executeWithoutResult(status -> {
                jdbc.queryForObject("SELECT id FROM sales WHERE id=? FOR UPDATE", Long.class, sale);
                saleLocked.countDown();
                await(orderRelease);
                long orderId = createOrderThroughProductionService();
                // A historical expired order still forbids editing after allocation has been
                // released.
                jdbc.update(
                    "UPDATE orders SET status='EXPIRED',payment_status='FAILED',allocation_state='RELEASED' WHERE id=?",
                    orderId);
                jdbc.update("UPDATE sales SET held_quantity=0 WHERE id=?", sale);
                jdbc.update(
                    "UPDATE sale_member_usage SET held_quantity=0 WHERE sale_id=? AND member_id=?",
                    sale,
                    buyer);
                orderCommittedState.set(snapshot());
              }));
      await(saleLocked);
      inspectRelease.countDown();
      awaitOwnedLockWait("sales", sale);
      orderRelease.countDown();
      order.get(15, TimeUnit.SECONDS);
      assertThat(editor.get(15, TimeUnit.SECONDS)).isEqualTo(ProductErrorCode.SALE_NOT_EDITABLE);
      var after = snapshot();
      assertThat(after)
          .as("Editor adds no changes to committed order transaction")
          .isEqualTo(orderCommittedState.get());
      assertThat(editableSaleValues()).isEqualTo(originalSaleValues);
      for (String table :
          List.of("products", "product_images", "product_description_images", "product_checks")) {
        assertThat(after.get(table)).isEqualTo(before.get(table));
      }
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM orders WHERE sale_id=? AND status='EXPIRED'",
                  Integer.class,
                  sale))
          .isEqualTo(1);
    } finally {
      inspectRelease.countDown();
      orderRelease.countDown();
      stop(pool);
    }
  }

  @Test
  void orderWaitsForEditCommitAndUsesCommittedPriceAndSnapshot() throws Exception {
    CountDownLatch changed = new CountDownLatch(1), release = new CountDownLatch(1);
    probe.after =
        id -> {
          if (id.equals(MAPPER + "insertProductChecks")) {
            changed.countDown();
            await(release);
          }
        };
    var before = snapshot();
    ExecutorService pool = pool(2);
    try {
      Future<?> editor = pool.submit(() -> replace("Committed before order", 1, 1));
      await(changed);
      assertThat(snapshot())
          .as("Other connection sees old committed rows during replacement")
          .isEqualTo(before);
      Future<Long> order =
          pool.submit(() ->
              tx().execute(status -> {
                jdbc.queryForObject("SELECT id FROM sales WHERE id=? FOR UPDATE", Long.class, sale);
                return createOrderThroughProductionService();
              }));
      awaitOwnedLockWait("sales", sale);
      release.countDown();
      editor.get(15, TimeUnit.SECONDS);
      long orderId = order.get(15, TimeUnit.SECONDS);
      assertThat(
              jdbc.queryForObject("SELECT unit_price FROM orders WHERE id=?", Long.class, orderId))
          .isEqualTo(200);
      assertThat(
              jdbc.queryForObject(
                  "SELECT JSON_UNQUOTE(JSON_EXTRACT(product_snapshot,'$.name')) FROM orders WHERE id=?",
                  String.class,
                  orderId))
          .isEqualTo("Committed before order");
    } finally {
      release.countDown();
      stop(pool);
    }
  }

  @Test
  void lateConstraintFailureRollsBackBothVersionsAndEveryRelatedRow() throws Exception {
    var before = snapshot();
    CountDownLatch changed = new CountDownLatch(1), release = new CountDownLatch(1);
    probe.after =
        id -> {
          if (id.equals(MAPPER + "deleteProductChecks")) {
            // Both entities, gallery and body references already changed in this transaction.
            changed.countDown();
            await(release);
            jdbc.update(
                "INSERT INTO product_images(product_id,file_id,display_order) VALUES (?,?,0)",
                product,
                gallery2);
          }
        };
    ExecutorService pool = pool(1);
    try {
      Future<?> editor =
          pool.submit(() ->
              assertThatThrownBy(() -> replace("Must rollback", 1, 1))
                  .hasRootCauseInstanceOf(java.sql.SQLIntegrityConstraintViolationException.class));
      await(changed);
      assertThat(snapshot()).as("Uncommitted partial replacement is invisible").isEqualTo(before);
      release.countDown();
      editor.get(15, TimeUnit.SECONDS);
      assertThat(snapshot())
          .as("All original values and timestamps survive SQL constraint failure")
          .isEqualTo(before);
    } finally {
      release.countDown();
      stop(pool);
    }
  }

  @Test
  void explicitOuterRollbackRestoresEvenCompletedReplacement() {
    var before = snapshot();
    tx().executeWithoutResult(status -> {
      var response = replace("Rollback completed edit", 1, 1);
      assertThat(response.productVersion()).isEqualTo(2);
      assertThat(
              jdbc.queryForObject(
                  "SELECT version FROM products WHERE id=?", Integer.class, product))
          .isEqualTo(2);
      status.setRollbackOnly();
    });
    assertThat(snapshot()).isEqualTo(before);
  }

  @Test
  void externalFailureLeavesExistingRowsUntouched() {
    var before = snapshot();
    inspection =
        () -> {
          throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
        };
    assertCode(() -> replace("Failed check", 1, 1), CommonErrorCode.SERVICE_UNAVAILABLE);
    assertThat(snapshot()).isEqualTo(before);
  }

  private SellerSaleRegistrationResponse replace(String name, int pv, int sv) {
    return service.replace(
        seller,
        String.valueOf(sale),
        new ProductSaleReplaceRequest(
            input(name, gallery2, body2), saleInput(200, base.plusSeconds(7200)), pv, sv));
  }

  private ProductRegistrationInput input(String name, long gallery, long body) {
    return new ProductRegistrationInput(
        String.valueOf(category),
        name,
        "P152-MODEL",
        null,
        "P152-SKU",
        "Test brand",
        "Test manufacturer",
        null,
        null,
        Map.of(),
        Map.of("origin", name.equals("Original") ? "P152 original origin" : "P152 changed origin"),
        "Synthetic quality guarantee",
        json.readTree(
            "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"Synthetic description\"}]},{\"type\":\"image\",\"attrs\":{\"file_id\":\""
                + body
                + "\"}}]}"),
        "SAFETY_CONFIRMATION",
        "P152-CERT",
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

  private ProductCheckAssessmentResponse passing(
      String name, String model, String derivative, String manufacturer, String number) {
    String at = time.get().toString();
    return new ProductCheckAssessmentResponse(
        new ProductCheckInputsResponse(
            String.valueOf(category),
            name,
            model,
            derivative,
            manufacturer,
            "SAFETY_CONFIRMATION",
            number),
        List.of(
            new ProductCertificationCheckResponse(
                "CERTIFICATION", "SUCCESS", "MATCH", at, false, null, List.of(), List.of()),
            new ProductRecallCheckResponse(
                "RECALL",
                "EMPTY",
                "NOT_APPLICABLE",
                at,
                false,
                new ProductRecallScopeCheckResponse<>(
                    "EMPTY", "NOT_APPLICABLE", false, at, null, List.of(), List.of()),
                new ProductRecallScopeCheckResponse<>(
                    "EMPTY", "NOT_APPLICABLE", false, at, null, List.of(), List.of()))),
        true,
        List.of(),
        List.of());
  }

  private long createOrderThroughProductionService() {
    jdbc.update("UPDATE sales SET held_quantity=1 WHERE id=?", sale);
    jdbc.update(
        "INSERT INTO sale_member_usage(sale_id,member_id,held_quantity,paid_quantity) VALUES (?,?,1,0)",
        sale,
        buyer);
    long reservation =
        insert(
            "order_reservations",
            """
            INSERT INTO order_reservations(buyer_id,sale_id,quantity,client_request_id,state,expires_at,created_at)
            VALUES (?,?,1,?,'HELD',?,?)
            """,
            buyer,
            sale,
            UUID.randomUUID().toString(),
            utc(time.get().plusSeconds(1800)),
            utc(time.get()));
    var result =
        orders.createOrder(
            buyer,
            new CreateOrderRequest(
                UUID.randomUUID().toString(),
                String.valueOf(reservation),
                String.valueOf(sale),
                1,
                new OrderAddressRequest(
                    "Synthetic Recipient", "09900000000", "00000", "Synthetic road", null, null),
                true));
    long id = Long.parseLong(result.response().order().id());
    created.computeIfAbsent("orders", ignored -> new ArrayList<>()).add(id);
    return id;
  }

  private Map<String, Object> editableSaleValues() {
    // Only updated_at may change when the competing order allocates and releases inventory.
    return jdbc.queryForMap(
        """
        SELECT id, seller_id, product_id, title, category_id, unit_price, supply_quantity,
          per_member_limit, held_quantity, sold_quantity, starts_at, ends_at,
          delivery_fee, dispatch_notice, version, created_at
        FROM sales WHERE id=?
        """,
        sale);
  }

  private Map<String, Map<String, String>> snapshot() {
    Map<String, Map<String, String>> result = new LinkedHashMap<>();
    for (String table :
        List.of(
            "products",
            "sales",
            "product_images",
            "product_description_images",
            "product_checks")) {
      String column = table.equals("products") || table.equals("sales") ? "id" : "product_id";
      long id = table.equals("sales") ? sale : product;
      result.put(table, fingerprints(table, " WHERE " + column + "=?", new Object[] {id}));
    }
    return result;
  }

  private void awaitOwnedLockWait(String table, long id) {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (System.nanoTime() < deadline) {
      Integer waiting =
          jdbc.queryForObject(
              """
              SELECT COUNT(*) FROM performance_schema.data_lock_waits w
              JOIN performance_schema.data_locks b ON b.ENGINE_LOCK_ID=w.BLOCKING_ENGINE_LOCK_ID
              WHERE b.OBJECT_SCHEMA=DATABASE() AND b.OBJECT_NAME=? AND b.INDEX_NAME='PRIMARY' AND b.LOCK_DATA=?
              """,
              Integer.class,
              table,
              String.valueOf(id));
      if (waiting != null && waiting > 0) return;
      LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
    }
    throw new AssertionError("No actual MySQL row-lock wait observed for owned fixture");
  }

  private TransactionTemplate tx() {
    var tx = new TransactionTemplate(manager);
    tx.setTimeout(20);
    return tx;
  }

  private static LocalDateTime utc(Instant at) {
    return LocalDateTime.ofInstant(at, ZoneOffset.UTC);
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(15, TimeUnit.SECONDS))
        throw new AssertionError("Fixture synchronization timed out");
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(ex);
    }
  }

  private ExecutorService pool(int size) {
    ExecutorService pool = Executors.newFixedThreadPool(size);
    pools.add(pool);
    return pool;
  }

  private static void stop(ExecutorService pool) throws InterruptedException {
    pool.shutdownNow();
    assertThat(pool.awaitTermination(20, TimeUnit.SECONDS))
        .as("Fixture writers stopped before cleanup")
        .isTrue();
  }

  private static Object outcome(Callable<?> action) throws Exception {
    try {
      return action.call();
    } catch (ApiException ex) {
      return ex.errorCode();
    }
  }

  private void assertCode(Runnable action, ErrorCode code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(code));
  }

  private long member(String role, int serial) {
    String digits = UUID.randomUUID().toString().replaceAll("[^0-9]", "");
    long id =
        insert(
            "members",
            "INSERT INTO members(naver_subject,name,email,phone,nickname,region) VALUES (?,'P152 synthetic member',?,?,?,'P152 test region')",
            tag + serial,
            tag + serial + "@example.invalid",
            "099" + (digits + "00000000").substring(0, 8),
            "p152" + tag.substring(5, 15) + serial);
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

  private synchronized long insert(String table, String sql, Object... args) {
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

  private List<Long> ids(String table) {
    return created.getOrDefault(table, List.of());
  }

  private Map<String, String> fingerprints(String table, String predicate, Object[] args) {
    var columns =
        jdbc.queryForList(
            "SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? ORDER BY ORDINAL_POSITION",
            String.class,
            table);
    var keys =
        jdbc.queryForList(
            "SELECT COLUMN_NAME FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND CONSTRAINT_NAME='PRIMARY' ORDER BY ORDINAL_POSITION",
            String.class,
            table);
    assertThat(columns).isNotEmpty();
    assertThat(keys).isNotEmpty();
    String primary = keys.stream().map(ProductSaleMySqlIT::quote).collect(Collectors.joining(","));
    String values =
        columns.stream().map(ProductSaleMySqlIT::quote).collect(Collectors.joining(","));
    Map<String, String> rows = new LinkedHashMap<>();
    jdbc.query(
        "SELECT CAST(JSON_ARRAY("
            + primary
            + ") AS CHAR) AS row_key, SHA2(CAST(JSON_ARRAY("
            + values
            + ") AS CHAR),256) AS row_digest FROM "
            + quote(table)
            + predicate,
        rs -> {
          rows.put(rs.getString("row_key"), rs.getString("row_digest"));
        },
        args);
    return rows;
  }

  private static String quote(String identifier) {
    return "`" + identifier.replace("`", "``") + "`";
  }

  @TestConfiguration
  static class ProbeConfig {
    @Bean
    WriteProbe productWriteProbe() {
      return new WriteProbe();
    }
  }

  /**
   * Only test synchronization/error injection; all database commands still execute through MyBatis.
   */
  @Intercepts(
      @Signature(
          type = Executor.class,
          method = "update",
          args = {MappedStatement.class, Object.class}))
  static class WriteProbe implements Interceptor {
    volatile Consumer<String> after = id -> {};

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
      Object result = invocation.proceed();
      after.accept(((MappedStatement) invocation.getArgs()[0]).getId());
      return result;
    }
  }
}
