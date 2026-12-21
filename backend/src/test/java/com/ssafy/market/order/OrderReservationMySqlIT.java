package com.ssafy.market.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.order.domain.OrderReservationState;
import com.ssafy.market.order.dto.request.CreateOrderReservationRequest;
import com.ssafy.market.order.error.OrderErrorCode;
import com.ssafy.market.order.service.OrderReservationResult;
import com.ssafy.market.order.service.OrderReservationService;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.ActiveProfiles;

/**
 * Explicit opt-in real MySQL 8.4 integration and concurrency verification for ORDER-10.
 *
 * <p>Run with: {@code ./mvnw -Dtest=OrderReservationMySqlIT test}
 */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=false",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
    })
@ActiveProfiles("db")
class OrderReservationMySqlIT {

  @Autowired private OrderReservationService orderReservationService;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final List<Long> createdCategoryIds = new ArrayList<>();
  private final List<Long> createdMemberIds = new ArrayList<>();
  private final List<Long> createdProductIds = new ArrayList<>();
  private final List<Long> createdSaleIds = new ArrayList<>();

  private long leafCategoryId;
  private long sellerId;
  private long buyerAId;
  private long buyerBId;

  @BeforeEach
  void setUpBaseFixtures() {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    long parentCategoryId = insertCategory(null, "IT_PARENT_" + tag, "IT대분류");
    leafCategoryId = insertCategory(parentCategoryId, "IT_LEAF_" + tag, "IT품목");
    jdbcTemplate.update(
        """
        INSERT INTO category_certification_types (
          category_id, certification_type, number_required, lookup_supported,
          allow_cert_empty, allow_unsupported, match_required, guidance
        ) VALUES (?, 'SAFETY_CONFIRMATION', 1, 1, 0, 0, 1, 'IT 안내')
        """,
        leafCategoryId);

    sellerId = insertMember("it-seller-" + tag, "SELLER");
    jdbcTemplate.update(
        """
        INSERT INTO seller_profiles (
          member_id, legal_name, birth_date_enc, postal_code, road_address_enc,
          detail_address_enc, display_name, store_url, introduction, customer_phone
        ) VALUES (?, '테스트판매자', NULL, '06236', 'enc-road', NULL, '테스트스토어', NULL, '소개글', '01012345678')
        """,
        sellerId);
    buyerAId = insertMember("it-buyerA-" + tag, "MEMBER");
    buyerBId = insertMember("it-buyerB-" + tag, "MEMBER");
  }

  @AfterEach
  void tearDownFixtures() {
    for (Long saleId : createdSaleIds) {
      jdbcTemplate.update("DELETE FROM order_reservations WHERE sale_id = ?", saleId);
      jdbcTemplate.update("DELETE FROM sale_member_usage WHERE sale_id = ?", saleId);
      jdbcTemplate.update("DELETE FROM sales WHERE id = ?", saleId);
    }
    for (Long productId : createdProductIds) {
      jdbcTemplate.update("DELETE FROM product_checks WHERE product_id = ?", productId);
      jdbcTemplate.update("DELETE FROM products WHERE id = ?", productId);
    }
    for (Long memberId : createdMemberIds) {
      jdbcTemplate.update("DELETE FROM seller_profiles WHERE member_id = ?", memberId);
      jdbcTemplate.update("DELETE FROM member_roles WHERE member_id = ?", memberId);
      jdbcTemplate.update("DELETE FROM members WHERE id = ?", memberId);
    }
    if (leafCategoryId > 0) {
      jdbcTemplate.update(
          "DELETE FROM category_certification_types WHERE category_id = ?", leafCategoryId);
    }
    for (int i = createdCategoryIds.size() - 1; i >= 0; i--) {
      jdbcTemplate.update("DELETE FROM categories WHERE id = ?", createdCategoryIds.get(i));
    }
    createdSaleIds.clear();
    createdProductIds.clear();
    createdMemberIds.clear();
    createdCategoryIds.clear();
  }

  @Test
  void lastOneStockRaceAllowsExactlyOneBuyerAndCreatesNoOrder() throws Exception {
    long productId = insertValidProduct();
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    long saleId = insertSale(productId, 1, 1, now.minusMinutes(10), now.plusHours(1));

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      Future<Object> f1 =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            try {
              return orderReservationService.createReservation(
                  buyerAId,
                  new CreateOrderReservationRequest(
                      UUID.randomUUID().toString(), String.valueOf(saleId), 1));
            } catch (ApiException ex) {
              return ex;
            }
          });
      Future<Object> f2 =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            try {
              return orderReservationService.createReservation(
                  buyerBId,
                  new CreateOrderReservationRequest(
                      UUID.randomUUID().toString(), String.valueOf(saleId), 1));
            } catch (ApiException ex) {
              return ex;
            }
          });

      ready.await();
      start.countDown();

      List<Object> outcomes = List.of(f1.get(), f2.get());
      long successes =
          outcomes.stream()
              .filter(o -> o instanceof OrderReservationResult r && r.created())
              .count();
      long soldOuts =
          outcomes.stream()
              .filter(
                  o -> o instanceof ApiException ex && ex.errorCode() == OrderErrorCode.SOLD_OUT)
              .count();

      assertThat(successes).isEqualTo(1);
      assertThat(soldOuts).isEqualTo(1);
      Integer held =
          jdbcTemplate.queryForObject(
              "SELECT held_quantity FROM sales WHERE id = ?", Integer.class, saleId);
      Integer orderCount =
          jdbcTemplate.queryForObject(
              "SELECT COUNT(*) FROM orders WHERE sale_id = ?", Integer.class, saleId);
      assertThat(held).isEqualTo(1);
      assertThat(orderCount).isZero();
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void sameMemberMultiTabEnforcesCumulativeLimitAtomically() throws Exception {
    long productId = insertValidProduct();
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    long saleId = insertSale(productId, 5, 2, now.minusMinutes(10), now.plusHours(1));

    int threads = 5;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch ready = new CountDownLatch(threads);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<Object>> futures = new ArrayList<>();
      for (int i = 0; i < threads; i++) {
        futures.add(
            pool.submit(() -> {
              ready.countDown();
              start.await();
              try {
                return orderReservationService.createReservation(
                    buyerAId,
                    new CreateOrderReservationRequest(
                        UUID.randomUUID().toString(), String.valueOf(saleId), 1));
              } catch (ApiException ex) {
                return ex;
              }
            }));
      }
      ready.await();
      start.countDown();

      List<Object> outcomes = new ArrayList<>();
      for (Future<Object> f : futures) {
        outcomes.add(f.get());
      }
      long successes =
          outcomes.stream()
              .filter(o -> o instanceof OrderReservationResult r && r.created())
              .count();
      long limitErrors =
          outcomes.stream()
              .filter(o ->
                  o instanceof ApiException ex
                      && ex.errorCode() == OrderErrorCode.MEMBER_LIMIT_EXCEEDED)
              .count();

      assertThat(successes).isEqualTo(2);
      assertThat(limitErrors).isEqualTo(3);

      Integer saleHeld =
          jdbcTemplate.queryForObject(
              "SELECT held_quantity FROM sales WHERE id = ?", Integer.class, saleId);
      Integer memberHeld =
          jdbcTemplate.queryForObject(
              "SELECT held_quantity FROM sale_member_usage WHERE sale_id = ? AND member_id = ?",
              Integer.class,
              saleId,
              buyerAId);
      assertThat(saleHeld).isEqualTo(2);
      assertThat(memberHeld).isEqualTo(2);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void sameUuidConvergesUnderConcurrencyAndRejectsDifferentInput() throws Exception {
    long productId = insertValidProduct();
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    long saleId = insertSale(productId, 5, 5, now.minusMinutes(10), now.plusHours(1));
    String sharedUuid = UUID.randomUUID().toString();

    int threads = 4;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch ready = new CountDownLatch(threads);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<OrderReservationResult>> futures = new ArrayList<>();
      for (int i = 0; i < threads; i++) {
        futures.add(
            pool.submit(() -> {
              ready.countDown();
              start.await();
              return orderReservationService.createReservation(
                  buyerAId,
                  new CreateOrderReservationRequest(sharedUuid, String.valueOf(saleId), 1));
            }));
      }
      ready.await();
      start.countDown();

      List<OrderReservationResult> results = new ArrayList<>();
      for (Future<OrderReservationResult> f : futures) {
        results.add(f.get());
      }
      Set<Long> ids = results.stream().map(r -> r.reservation().id()).collect(Collectors.toSet());
      long createdCount = results.stream().filter(OrderReservationResult::created).count();

      assertThat(ids).hasSize(1);
      assertThat(createdCount).isEqualTo(1);
      assertThat(results.get(0).reservation().state()).isEqualTo(OrderReservationState.HELD);
      assertThat(results.get(0).reservation().expiresAt())
          .isEqualTo(results.get(0).reservation().createdAt().plusMinutes(30));

      Integer saleHeld =
          jdbcTemplate.queryForObject(
              "SELECT held_quantity FROM sales WHERE id = ?", Integer.class, saleId);
      assertThat(saleHeld).isEqualTo(1);
    } finally {
      pool.shutdownNow();
    }

    assertThatThrownBy(() ->
            orderReservationService.createReservation(
                buyerAId, new CreateOrderReservationRequest(sharedUuid, String.valueOf(saleId), 2)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.IDEMPOTENCY_CONFLICT);

    // Concurrent same UUID across two different sales must not deadlock and must converge to 1 win
    // + 1 conflict
    long productId2 = insertValidProduct();
    long saleId2 = insertSale(productId2, 5, 5, now.minusMinutes(10), now.plusHours(1));
    String crossSaleUuid = UUID.randomUUID().toString();
    ExecutorService crossPool = Executors.newFixedThreadPool(2);
    CountDownLatch crossReady = new CountDownLatch(2);
    CountDownLatch crossStart = new CountDownLatch(1);
    try {
      Future<Object> f1 =
          crossPool.submit(() -> {
            crossReady.countDown();
            crossStart.await();
            try {
              return orderReservationService.createReservation(
                  buyerAId,
                  new CreateOrderReservationRequest(crossSaleUuid, String.valueOf(saleId), 1));
            } catch (ApiException ex) {
              return ex;
            }
          });
      Future<Object> f2 =
          crossPool.submit(() -> {
            crossReady.countDown();
            crossStart.await();
            try {
              return orderReservationService.createReservation(
                  buyerAId,
                  new CreateOrderReservationRequest(crossSaleUuid, String.valueOf(saleId2), 1));
            } catch (ApiException ex) {
              return ex;
            }
          });
      crossReady.await();
      crossStart.countDown();

      List<Object> outcomes = List.of(f1.get(), f2.get());
      long wins =
          outcomes.stream()
              .filter(o -> o instanceof OrderReservationResult r && r.created())
              .count();
      long conflicts =
          outcomes.stream()
              .filter(o ->
                  o instanceof ApiException ex
                      && ex.errorCode() == CommonErrorCode.IDEMPOTENCY_CONFLICT)
              .count();
      assertThat(wins).isEqualTo(1);
      assertThat(conflicts).isEqualTo(1);
    } finally {
      crossPool.shutdownNow();
    }
  }

  @Test
  void enforcesPeriodRestrictionAndAggregationMismatchBlockingOnRealMySql() {
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);

    long validProduct = insertValidProduct();
    long futureSale = insertSale(validProduct, 5, 2, now.plusMinutes(5), now.plusHours(1));
    assertThatThrownBy(() ->
            orderReservationService.createReservation(
                buyerAId,
                new CreateOrderReservationRequest(
                    UUID.randomUUID().toString(), String.valueOf(futureSale), 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.SALE_NOT_STARTED);

    long validProduct2 = insertValidProduct();
    long endedSale = insertSale(validProduct2, 5, 2, now.minusHours(2), now.minusSeconds(1));
    assertThatThrownBy(() ->
            orderReservationService.createReservation(
                buyerAId,
                new CreateOrderReservationRequest(
                    UUID.randomUUID().toString(), String.valueOf(endedSale), 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.SALE_ENDED);

    long restrictedProduct =
        insertProduct("ERROR", "NOT_APPLICABLE", null, "EMPTY", "NOT_APPLICABLE", false);
    long restrictedSale =
        insertSale(restrictedProduct, 5, 2, now.minusMinutes(5), now.plusHours(1));
    assertThatThrownBy(() ->
            orderReservationService.createReservation(
                buyerAId,
                new CreateOrderReservationRequest(
                    UUID.randomUUID().toString(), String.valueOf(restrictedSale), 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.PRODUCT_RESTRICTED);

    long mismatchProduct = insertValidProduct();
    long mismatchSale = insertSale(mismatchProduct, 5, 2, now.minusMinutes(5), now.plusHours(1));
    jdbcTemplate.update("UPDATE sales SET held_quantity = 1 WHERE id = ?", mismatchSale);

    assertThatThrownBy(() ->
            orderReservationService.createReservation(
                buyerAId,
                new CreateOrderReservationRequest(
                    UUID.randomUUID().toString(), String.valueOf(mismatchSale), 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INTERNAL_ERROR);

    Integer remainingHeld =
        jdbcTemplate.queryForObject(
            "SELECT held_quantity FROM sales WHERE id = ?", Integer.class, mismatchSale);
    Integer reservationCount =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM order_reservations WHERE sale_id = ?",
            Integer.class,
            mismatchSale);
    assertThat(remainingHeld).isEqualTo(1);
    assertThat(reservationCount).isZero();
  }

  private long insertCategory(Long parentId, String code, String name) {
    KeyHolder keyHolder = new GeneratedKeyHolder();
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
        keyHolder);
    long id = keyHolder.getKey().longValue();
    createdCategoryIds.add(id);
    return id;
  }

  private long insertMember(String suffix, String role) {
    String digits = String.valueOf(Math.abs(suffix.hashCode()) % 100_000_000);
    String phone = "010" + "0".repeat(8 - digits.length()) + digits;
    String nickname = ("u" + suffix.replaceAll("[^a-zA-Z0-9]", "")).substring(0, 12);
    KeyHolder keyHolder = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO members (naver_subject, name, email, phone, nickname, region)
                  VALUES (?, '테스트회원', ?, ?, ?, '역삼동')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setString(1, "sub-" + suffix);
          ps.setString(2, suffix + "@example.com");
          ps.setString(3, phone);
          ps.setString(4, nickname);
          return ps;
        },
        keyHolder);
    long id = keyHolder.getKey().longValue();
    createdMemberIds.add(id);
    jdbcTemplate.update("INSERT INTO member_roles (member_id, role_code) VALUES (?, ?)", id, role);
    return id;
  }

  private long insertValidProduct() {
    return insertProduct("SUCCESS", "MATCH", false, "EMPTY", "NOT_APPLICABLE", false);
  }

  private long insertProduct(
      String certResult,
      String certMatch,
      Boolean certRestricted,
      String recallResult,
      String recallMatch,
      Boolean recallRestricted) {
    KeyHolder keyHolder = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO products (
                    seller_id, category_id, name, quality_assurance, description_doc,
                    certification_type, certification_number
                  ) VALUES (?, ?, '테스트유모차', '품질보증안내', JSON_OBJECT('type', 'doc'),
                            'SAFETY_CONFIRMATION', 'CB061R123-4567')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setLong(1, sellerId);
          ps.setLong(2, leafCategoryId);
          return ps;
        },
        keyHolder);
    long productId = keyHolder.getKey().longValue();
    createdProductIds.add(productId);
    LocalDateTime checkedAt = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    jdbcTemplate.update(
        """
        INSERT INTO product_checks (
          product_id, check_kind, result_status, match_status, restriction_found, result_data, checked_at
        ) VALUES (?, 'CERTIFICATION', ?, ?, ?, JSON_OBJECT(), ?),
                 (?, 'RECALL', ?, ?, ?, JSON_OBJECT(), ?)
        """,
        productId,
        certResult,
        certMatch,
        certRestricted,
        checkedAt,
        productId,
        recallResult,
        recallMatch,
        recallRestricted,
        checkedAt);
    return productId;
  }

  private long insertSale(
      long productId,
      int supply,
      int perMemberLimit,
      LocalDateTime startsAt,
      LocalDateTime endsAt) {
    KeyHolder keyHolder = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO sales (
                    seller_id, product_id, title, category_id, unit_price,
                    supply_quantity, per_member_limit, held_quantity, sold_quantity,
                    starts_at, ends_at, delivery_fee, dispatch_notice
                  ) VALUES (?, ?, '테스트판매글', ?, 10000, ?, ?, 0, 0, ?, ?, 3000, '출고안내')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setLong(1, sellerId);
          ps.setLong(2, productId);
          ps.setLong(3, leafCategoryId);
          ps.setInt(4, supply);
          ps.setInt(5, perMemberLimit);
          ps.setObject(6, startsAt);
          ps.setObject(7, endsAt);
          return ps;
        },
        keyHolder);
    long saleId = keyHolder.getKey().longValue();
    createdSaleIds.add(saleId);
    return saleId;
  }
}
