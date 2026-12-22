package com.ssafy.market.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.order.domain.OrderExpirationSummary;
import com.ssafy.market.order.dto.request.CreateOrderRequest;
import com.ssafy.market.order.dto.request.CreateOrderReservationRequest;
import com.ssafy.market.order.dto.request.OrderAddressRequest;
import com.ssafy.market.order.error.OrderErrorCode;
import com.ssafy.market.order.service.OrderExpirationService;
import com.ssafy.market.order.service.OrderReservationResult;
import com.ssafy.market.order.service.OrderReservationService;
import com.ssafy.market.order.service.OrderResult;
import com.ssafy.market.order.service.OrderService;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import org.springframework.transaction.support.TransactionOperations;

/**
 * Explicit opt-in real MySQL 8.4 integration and concurrency verification for reservation/order
 * expiration and single-return guarantees (#134).
 *
 * <p>Run with: {@code ./mvnw -Dtest=OrderExpirationMySqlIT test}
 */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=true",
      "app.security.pii.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.order.expiration.enabled=false"
    })
@ActiveProfiles("db")
class OrderExpirationMySqlIT {

  @Autowired private OrderReservationService orderReservationService;
  @Autowired private OrderService orderService;
  @Autowired private OrderExpirationService orderExpirationService;
  @Autowired private TransactionOperations transactionOperations;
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
    long parentCategoryId = insertCategory(null, "EXP_IT_P_" + tag, "만료IT대분류");
    leafCategoryId = insertCategory(parentCategoryId, "EXP_IT_L_" + tag, "만료IT품목");
    jdbcTemplate.update(
        """
        INSERT INTO category_certification_types (
          category_id, certification_type, number_required, lookup_supported,
          allow_cert_empty, allow_unsupported, match_required, guidance
        ) VALUES (?, 'SAFETY_CONFIRMATION', 1, 1, 0, 0, 1, 'IT 안내')
        """,
        leafCategoryId);

    sellerId = insertMember("exp-seller-" + tag, "SELLER");
    jdbcTemplate.update(
        """
        INSERT INTO seller_profiles (
          member_id, legal_name, birth_date_enc, postal_code, road_address_enc,
          detail_address_enc, display_name, store_url, introduction, customer_phone
        ) VALUES (?, '테스트판매자', NULL, '06236', 'enc-road', NULL, '테스트스토어', NULL, '소개글', '01012345678')
        """,
        sellerId);
    buyerAId = insertMember("exp-buyerA-" + tag, "MEMBER");
    buyerBId = insertMember("exp-buyerB-" + tag, "MEMBER");
  }

  @AfterEach
  void tearDownFixtures() {
    for (Long saleId : createdSaleIds) {
      jdbcTemplate.update(
          """
          DELETE po FROM payment_operations po
          INNER JOIN orders o ON o.id = po.order_id
          WHERE o.sale_id = ?
          """,
          saleId);
      jdbcTemplate.update("DELETE FROM orders WHERE sale_id = ?", saleId);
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
  void expiresUnusedHeldReservationOnceAndAllowsNewReservationAfterReturn() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 2, 2, now.minusMinutes(40), now.plusHours(1));

    OrderReservationResult reserved =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(saleId), 2));
    long rsvId = reserved.reservation().id();
    backdateHeldReservation(rsvId, now.minusMinutes(31));

    OrderExpirationSummary first = orderExpirationService.expireExpiredAllocations();
    assertThat(first.expiredReservations()).isGreaterThanOrEqualTo(1);

    Map<String, Object> rsvRow =
        jdbcTemplate.queryForMap(
            "SELECT state, consumed_at, released_at FROM order_reservations WHERE id = ?", rsvId);
    assertThat(rsvRow.get("state")).isEqualTo("RELEASED");
    assertThat(rsvRow.get("consumed_at")).isNull();
    assertThat(rsvRow.get("released_at")).isNotNull();
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);

    // Repeated expiration is idempotent and never double-returns.
    assertThat(orderExpirationService.expireReservation(rsvId)).isFalse();
    OrderExpirationSummary second = orderExpirationService.expireExpiredAllocations();
    assertThat(second.expiredReservations()).isZero();
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);

    // Returned allocation is reusable and passes aggregation consistency check.
    OrderReservationResult reReserved =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(saleId), 2));
    assertThat(reReserved.created()).isTrue();
    assertSaleAndMemberCounts(saleId, buyerAId, 2, 0, 2, 0);
  }

  @Test
  void expiresReadyOrderOnceWithoutDoubleReturningConsumedReservationAndPreservesZeroWonOrder() {
    long paidProductId = insertValidProduct();
    long freeProductId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long paidSaleId =
        insertSale(paidProductId, 15_000L, 3_000L, 4, 2, now.minusMinutes(40), now.plusHours(1));
    long freeSaleId =
        insertSale(freeProductId, 0L, 0L, 2, 2, now.minusMinutes(40), now.plusHours(1));

    OrderReservationResult paidRsv =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(paidSaleId), 2));
    OrderResult paidOrder =
        orderService.createOrder(
            buyerAId,
            new CreateOrderRequest(
                UUID.randomUUID().toString(),
                String.valueOf(paidRsv.reservation().id()),
                String.valueOf(paidSaleId),
                2,
                sampleAddress(),
                true));
    long paidOrderId = Long.parseLong(paidOrder.response().order().id());
    backdateConsumedReservationAndOrder(
        paidRsv.reservation().id(), paidOrderId, now.minusMinutes(35), now.minusMinutes(34));

    OrderReservationResult freeRsv =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(freeSaleId), 1));
    OrderResult freeOrder =
        orderService.createOrder(
            buyerAId,
            new CreateOrderRequest(
                UUID.randomUUID().toString(),
                String.valueOf(freeRsv.reservation().id()),
                String.valueOf(freeSaleId),
                1,
                sampleAddress(),
                true));
    long freeOrderId = Long.parseLong(freeOrder.response().order().id());
    backdateConsumedReservationAndOrder(
        freeRsv.reservation().id(), freeOrderId, now.minusMinutes(35), now.minusMinutes(34));

    // Expiring the consumed reservation directly must be a no-op.
    assertThat(orderExpirationService.expireReservation(paidRsv.reservation().id())).isFalse();
    assertSaleAndMemberCounts(paidSaleId, buyerAId, 2, 0, 2, 0);

    // Sweeping expires only the READY order and returns its allocation once.
    OrderExpirationSummary summary = orderExpirationService.expireExpiredAllocations();
    assertThat(summary.expiredOrders()).isGreaterThanOrEqualTo(1);

    Map<String, Object> paidRsvRow =
        jdbcTemplate.queryForMap(
            "SELECT state, consumed_at, released_at FROM order_reservations WHERE id = ?",
            paidRsv.reservation().id());
    assertThat(paidRsvRow.get("state")).isEqualTo("CONSUMED");
    assertThat(paidRsvRow.get("consumed_at")).isNotNull();
    assertThat(paidRsvRow.get("released_at")).isNull();

    Map<String, Object> paidOrderRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state, payment_key FROM orders WHERE id = ?",
            paidOrderId);
    assertThat(paidOrderRow.get("status")).isEqualTo("EXPIRED");
    assertThat(paidOrderRow.get("payment_status")).isEqualTo("FAILED");
    assertThat(paidOrderRow.get("allocation_state")).isEqualTo("RELEASED");
    assertThat(paidOrderRow.get("payment_key")).isNull();
    assertSaleAndMemberCounts(paidSaleId, buyerAId, 0, 0, 0, 0);

    // Repeated expiration does nothing.
    assertThat(orderExpirationService.expireOrder(paidOrderId)).isFalse();
    assertSaleAndMemberCounts(paidSaleId, buyerAId, 0, 0, 0, 0);

    // 0-won NO_CHARGE PAID order is never expired.
    Map<String, Object> freeOrderRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?",
            freeOrderId);
    assertThat(freeOrderRow.get("status")).isEqualTo("PAID");
    assertThat(freeOrderRow.get("payment_status")).isEqualTo("SUCCEEDED");
    assertThat(freeOrderRow.get("allocation_state")).isEqualTo("SOLD");
    assertSaleAndMemberCounts(freeSaleId, buyerAId, 0, 1, 0, 1);
  }

  @Test
  void preservesApprovingAndApprovalUnknownOrdersPastExpiration() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 12_000L, 3_000L, 10, 5, now.minusMinutes(60), now.plusHours(1));

    long approvingOrderId = createBackdatedReadyOrder(saleId, buyerAId, 2, now);
    long unknownOrderId = createBackdatedReadyOrder(saleId, buyerBId, 3, now);

    jdbcTemplate.update(
        "UPDATE orders SET payment_status = 'APPROVING', payment_key = ? WHERE id = ?",
        "pk-approving-" + approvingOrderId,
        approvingOrderId);
    insertPaymentOperation(approvingOrderId, "IN_FLIGHT");

    jdbcTemplate.update(
        "UPDATE orders SET payment_status = 'APPROVAL_UNKNOWN', payment_key = ? WHERE id = ?",
        "pk-unknown-" + unknownOrderId,
        unknownOrderId);
    insertPaymentOperation(unknownOrderId, "UNKNOWN");

    orderExpirationService.expireExpiredAllocations();
    assertThat(orderExpirationService.expireOrder(approvingOrderId)).isFalse();
    assertThat(orderExpirationService.expireOrder(unknownOrderId)).isFalse();

    Map<String, Object> approvingRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?",
            approvingOrderId);
    assertThat(approvingRow.get("status")).isEqualTo("PAYMENT_PENDING");
    assertThat(approvingRow.get("payment_status")).isEqualTo("APPROVING");
    assertThat(approvingRow.get("allocation_state")).isEqualTo("HELD");

    Map<String, Object> unknownRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?",
            unknownOrderId);
    assertThat(unknownRow.get("status")).isEqualTo("PAYMENT_PENDING");
    assertThat(unknownRow.get("payment_status")).isEqualTo("APPROVAL_UNKNOWN");
    assertThat(unknownRow.get("allocation_state")).isEqualTo("HELD");

    assertSaleAndMemberCounts(saleId, buyerAId, 5, 0, 2, 0);
    assertSaleAndMemberCounts(saleId, buyerBId, 5, 0, 3, 0);
  }

  @Test
  void preservesAllocationCreatedBeforeSaleEndUntilOwn30MinuteExpiration() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 3, now.minusMinutes(60), now.plusMinutes(5));

    OrderReservationResult rsvA =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(saleId), 1));
    OrderReservationResult rsvB =
        orderReservationService.createReservation(
            buyerBId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(saleId), 2));
    OrderResult orderB =
        orderService.createOrder(
            buyerBId,
            new CreateOrderRequest(
                UUID.randomUUID().toString(),
                String.valueOf(rsvB.reservation().id()),
                String.valueOf(saleId),
                2,
                sampleAddress(),
                true));
    long orderBId = Long.parseLong(orderB.response().order().id());

    // Move sale ends_at into the past while both reservations/orders still have ~20 minutes left.
    LocalDateTime createdBeforeEnd = now.minusMinutes(10);
    backdateHeldReservation(rsvA.reservation().id(), createdBeforeEnd);
    backdateConsumedReservationAndOrder(
        rsvB.reservation().id(), orderBId, createdBeforeEnd, createdBeforeEnd.plusMinutes(1));
    jdbcTemplate.update("UPDATE sales SET ends_at = ? WHERE id = ?", now.minusMinutes(5), saleId);

    // After sale end but before own expires_at: neither HELD reservation nor READY order expires.
    orderExpirationService.expireExpiredAllocations();
    assertThat(orderExpirationService.expireReservation(rsvA.reservation().id())).isFalse();
    assertThat(orderExpirationService.expireOrder(orderBId)).isFalse();
    assertSaleAndMemberCounts(saleId, buyerAId, 3, 0, 1, 0);
    assertSaleAndMemberCounts(saleId, buyerBId, 3, 0, 2, 0);

    // Buyer A can still convert the pre-end reservation into an order before its own expires_at.
    OrderResult orderA =
        orderService.createOrder(
            buyerAId,
            new CreateOrderRequest(
                UUID.randomUUID().toString(),
                String.valueOf(rsvA.reservation().id()),
                String.valueOf(saleId),
                1,
                sampleAddress(),
                true));
    assertThat(orderA.created()).isTrue();
    long orderAId = Long.parseLong(orderA.response().order().id());
    assertSaleAndMemberCounts(saleId, buyerAId, 3, 0, 1, 0);

    // Once own 30-minute expires_at passes, both READY orders expire and return once.
    OrderExpirationSummary afterOwnExpiry =
        orderExpirationService.expireExpiredAllocations(now.plusMinutes(21), 100);
    assertThat(afterOwnExpiry.expiredOrders()).isGreaterThanOrEqualTo(2);
    for (long expiredOrderId : List.of(orderAId, orderBId)) {
      Map<String, Object> row =
          jdbcTemplate.queryForMap(
              "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?",
              expiredOrderId);
      assertThat(row.get("status")).isEqualTo("EXPIRED");
      assertThat(row.get("payment_status")).isEqualTo("FAILED");
      assertThat(row.get("allocation_state")).isEqualTo("RELEASED");
    }
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
    assertSaleAndMemberCounts(saleId, buyerBId, 0, 0, 0, 0);
  }

  @Test
  void concurrentConversionAndExpirationAllowOnlyOnePathAcrossRounds() throws Exception {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 20, 20, now.minusMinutes(10), now.plusHours(1));

    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      int totalConvertedHeld = 0;
      for (int round = 0; round < 6; round++) {
        OrderReservationResult reserved =
            orderReservationService.createReservation(
                buyerAId,
                new CreateOrderReservationRequest(
                    UUID.randomUUID().toString(), String.valueOf(saleId), 1));
        long rsvId = reserved.reservation().id();
        LocalDateTime forcedExpiryNow = reserved.reservation().expiresAt().plusSeconds(1);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Future<Boolean> convertFuture =
            pool.submit(() -> {
              ready.countDown();
              start.await();
              try {
                OrderResult res =
                    orderService.createOrder(
                        buyerAId,
                        new CreateOrderRequest(
                            UUID.randomUUID().toString(),
                            String.valueOf(rsvId),
                            String.valueOf(saleId),
                            1,
                            sampleAddress(),
                            true));
                return res.created();
              } catch (ApiException ex) {
                assertThat(ex.errorCode())
                    .isIn(
                        OrderErrorCode.RESERVATION_NOT_AVAILABLE,
                        OrderErrorCode.RESERVATION_EXPIRED);
                return false;
              }
            });

        Future<Boolean> expireFuture =
            pool.submit(() -> {
              ready.countDown();
              start.await();
              return orderExpirationService.expireReservation(rsvId, forcedExpiryNow);
            });

        ready.await();
        start.countDown();

        boolean converted = convertFuture.get();
        boolean expired = expireFuture.get();
        assertThat(converted ^ expired).isTrue();

        Integer orderCount =
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM orders WHERE reservation_id = ?", Integer.class, rsvId);
        String rsvState =
            jdbcTemplate.queryForObject(
                "SELECT state FROM order_reservations WHERE id = ?", String.class, rsvId);

        if (converted) {
          totalConvertedHeld++;
          assertThat(orderCount).isEqualTo(1);
          assertThat(rsvState).isEqualTo("CONSUMED");
        } else {
          assertThat(orderCount).isZero();
          assertThat(rsvState).isEqualTo("RELEASED");
        }
        assertSaleAndMemberCounts(saleId, buyerAId, totalConvertedHeld, 0, totalConvertedHeld, 0);
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void concurrentOrderExpirationAndApprovalStartAllowOnlyOnePathAcrossRounds() throws Exception {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 20, 20, now.minusMinutes(60), now.plusHours(1));

    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      int totalApprovingHeld = 0;
      for (int round = 0; round < 6; round++) {
        long orderId = createBackdatedReadyOrder(saleId, buyerAId, 1, now);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Future<Boolean> expireFuture =
            pool.submit(() -> {
              ready.countDown();
              start.await();
              return orderExpirationService.expireOrder(orderId);
            });

        Future<Boolean> approveStartFuture =
            pool.submit(() -> {
              ready.countDown();
              start.await();
              return Boolean.TRUE.equals(
                  transactionOperations.execute(
                      status -> tryStartApprovalInCanonicalLockOrder(saleId, buyerAId, orderId)));
            });

        ready.await();
        start.countDown();

        boolean expired = expireFuture.get();
        boolean approvalStarted = approveStartFuture.get();
        assertThat(expired ^ approvalStarted).isTrue();

        Map<String, Object> orderRow =
            jdbcTemplate.queryForMap(
                "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?",
                orderId);
        Integer opCount =
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payment_operations WHERE order_id = ?",
                Integer.class,
                orderId);

        if (approvalStarted) {
          totalApprovingHeld++;
          assertThat(orderRow.get("status")).isEqualTo("PAYMENT_PENDING");
          assertThat(orderRow.get("payment_status")).isEqualTo("APPROVING");
          assertThat(orderRow.get("allocation_state")).isEqualTo("HELD");
          assertThat(opCount).isEqualTo(1);
        } else {
          assertThat(orderRow.get("status")).isEqualTo("EXPIRED");
          assertThat(orderRow.get("payment_status")).isEqualTo("FAILED");
          assertThat(orderRow.get("allocation_state")).isEqualTo("RELEASED");
          assertThat(opCount).isZero();
        }
        assertSaleAndMemberCounts(saleId, buyerAId, totalApprovingHeld, 0, totalApprovingHeld, 0);
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void concurrentExpirationWorkersReturnEachAllocationOnlyOnce() throws Exception {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 10, 10, now.minusMinutes(60), now.plusHours(1));

    OrderReservationResult unusedRsv =
        orderReservationService.createReservation(
            buyerAId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(saleId), 2));
    long unusedRsvId = unusedRsv.reservation().id();
    backdateHeldReservation(unusedRsvId, now.minusMinutes(32));
    long readyOrderId = createBackdatedReadyOrder(saleId, buyerAId, 3, now);
    assertSaleAndMemberCounts(saleId, buyerAId, 5, 0, 5, 0);

    int workers = 6;
    ExecutorService pool = Executors.newFixedThreadPool(workers);
    CountDownLatch ready = new CountDownLatch(workers);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<OrderExpirationSummary>> futures = new ArrayList<>();
    try {
      for (int i = 0; i < workers; i++) {
        futures.add(
            pool.submit(() -> {
              ready.countDown();
              start.await();
              int expiredRsv = orderExpirationService.expireReservation(unusedRsvId) ? 1 : 0;
              int expiredOrd = orderExpirationService.expireOrder(readyOrderId) ? 1 : 0;
              return new OrderExpirationSummary(expiredRsv, expiredOrd);
            }));
      }
      ready.await();
      start.countDown();

      int totalReservationsExpired = 0;
      int totalOrdersExpired = 0;
      for (Future<OrderExpirationSummary> future : futures) {
        OrderExpirationSummary summary = future.get();
        totalReservationsExpired += summary.expiredReservations();
        totalOrdersExpired += summary.expiredOrders();
      }
      assertThat(totalReservationsExpired).isEqualTo(1);
      assertThat(totalOrdersExpired).isEqualTo(1);
      assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
    } finally {
      pool.shutdownNow();
    }
  }

  private boolean tryStartApprovalInCanonicalLockOrder(long saleId, long buyerId, long orderId) {
    jdbcTemplate.queryForObject("SELECT id FROM sales WHERE id = ? FOR UPDATE", Long.class, saleId);
    jdbcTemplate.queryForObject(
        "SELECT held_quantity FROM sale_member_usage WHERE sale_id = ? AND member_id = ? FOR UPDATE",
        Integer.class,
        saleId,
        buyerId);
    Map<String, Object> orderRow =
        jdbcTemplate.queryForMap(
            """
            SELECT status, payment_status, allocation_state
            FROM orders
            WHERE id = ?
            FOR UPDATE
            """,
            orderId);
    if (!"PAYMENT_PENDING".equals(orderRow.get("status"))
        || !"READY".equals(orderRow.get("payment_status"))
        || !"HELD".equals(orderRow.get("allocation_state"))) {
      return false;
    }
    int updated =
        jdbcTemplate.update(
            """
            UPDATE orders
            SET payment_status = 'APPROVING',
                payment_key = ?
            WHERE id = ?
              AND status = 'PAYMENT_PENDING'
              AND payment_status = 'READY'
              AND allocation_state = 'HELD'
            """,
            "pk-race-" + orderId,
            orderId);
    if (updated != 1) {
      return false;
    }
    insertPaymentOperation(orderId, "IN_FLIGHT");
    return true;
  }

  private long createBackdatedReadyOrder(
      long saleId, long buyerId, int quantity, LocalDateTime now) {
    OrderReservationResult reserved =
        orderReservationService.createReservation(
            buyerId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(saleId), quantity));
    OrderResult order =
        orderService.createOrder(
            buyerId,
            new CreateOrderRequest(
                UUID.randomUUID().toString(),
                String.valueOf(reserved.reservation().id()),
                String.valueOf(saleId),
                quantity,
                sampleAddress(),
                true));
    long orderId = Long.parseLong(order.response().order().id());
    backdateConsumedReservationAndOrder(
        reserved.reservation().id(), orderId, now.minusMinutes(35), now.minusMinutes(34));
    return orderId;
  }

  private void backdateHeldReservation(long reservationId, LocalDateTime createdAt) {
    LocalDateTime expiresAt = createdAt.plusMinutes(30);
    jdbcTemplate.update(
        "UPDATE order_reservations SET created_at = ?, expires_at = ? WHERE id = ?",
        createdAt,
        expiresAt,
        reservationId);
  }

  private void backdateConsumedReservationAndOrder(
      long reservationId, long orderId, LocalDateTime rsvCreatedAt, LocalDateTime orderCreatedAt) {
    LocalDateTime expiresAt = rsvCreatedAt.plusMinutes(30);
    jdbcTemplate.update(
        """
        UPDATE order_reservations
        SET created_at = ?, expires_at = ?, consumed_at = ?
        WHERE id = ?
        """,
        rsvCreatedAt,
        expiresAt,
        orderCreatedAt,
        reservationId);
    jdbcTemplate.update(
        """
        UPDATE orders
        SET created_at = ?,
            expires_at = ?,
            paid_at = CASE WHEN paid_at IS NOT NULL THEN ? ELSE NULL END
        WHERE id = ?
        """,
        orderCreatedAt,
        expiresAt,
        orderCreatedAt,
        orderId);
  }

  private void insertPaymentOperation(long orderId, String status) {
    jdbcTemplate.update(
        """
        INSERT INTO payment_operations (
          order_id, kind, origin, request_id, idempotency_key, status
        ) VALUES (?, 'APPROVE', 'BUYER', ?, ?, ?)
        """,
        orderId,
        UUID.randomUUID().toString(),
        "idem-" + UUID.randomUUID(),
        status);
  }

  private void assertSaleAndMemberCounts(
      long saleId,
      long memberId,
      int expectedSaleHeld,
      int expectedSaleSold,
      int expectedMemberHeld,
      int expectedMemberPaid) {
    Map<String, Object> saleRow =
        jdbcTemplate.queryForMap(
            "SELECT held_quantity, sold_quantity FROM sales WHERE id = ?", saleId);
    assertThat(((Number) saleRow.get("held_quantity")).intValue()).isEqualTo(expectedSaleHeld);
    assertThat(((Number) saleRow.get("sold_quantity")).intValue()).isEqualTo(expectedSaleSold);

    Map<String, Object> usageRow =
        jdbcTemplate.queryForMap(
            "SELECT held_quantity, paid_quantity FROM sale_member_usage WHERE sale_id = ? AND member_id = ?",
            saleId,
            memberId);
    assertThat(((Number) usageRow.get("held_quantity")).intValue()).isEqualTo(expectedMemberHeld);
    assertThat(((Number) usageRow.get("paid_quantity")).intValue()).isEqualTo(expectedMemberPaid);
  }

  private OrderAddressRequest sampleAddress() {
    return new OrderAddressRequest(
        "홍길동", "010-1234-5678", "06236", "서울 강남구 테헤란로 123", "101호", null);
  }

  private LocalDateTime currentUtcNow() {
    return LocalDateTime.ofInstant(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
  }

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

  private long insertMember(String suffix, String role) {
    String digits = String.valueOf(Math.abs(suffix.hashCode()) % 100_000_000);
    String phone = "010" + "0".repeat(8 - digits.length()) + digits;
    String nickname = ("e" + suffix.replaceAll("[^a-zA-Z0-9]", "")).substring(0, 12);
    KeyHolder kh = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO members (naver_subject, name, email, phone, nickname, region)
                  VALUES (?, '테스터', ?, ?, ?, '강남구')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setString(1, "sub-" + suffix);
          ps.setString(2, suffix + "@example.com");
          ps.setString(3, phone);
          ps.setString(4, nickname);
          return ps;
        },
        kh);
    long id = kh.getKey().longValue();
    createdMemberIds.add(id);
    jdbcTemplate.update("INSERT INTO member_roles (member_id, role_code) VALUES (?, ?)", id, role);
    return id;
  }

  private long insertValidProduct() {
    KeyHolder kh = new GeneratedKeyHolder();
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
        kh);
    long productId = kh.getKey().longValue();
    createdProductIds.add(productId);

    LocalDateTime checkedAt = currentUtcNow().minusMinutes(5);
    jdbcTemplate.update(
        """
        INSERT INTO product_checks (
          product_id, check_kind, result_status, match_status, restriction_found, result_data, checked_at
        ) VALUES (?, 'CERTIFICATION', 'SUCCESS', 'MATCH', FALSE, JSON_OBJECT(), ?),
                 (?, 'RECALL', 'EMPTY', 'NOT_APPLICABLE', FALSE, JSON_OBJECT(), ?)
        """,
        productId,
        checkedAt,
        productId,
        checkedAt);
    return productId;
  }

  private long insertSale(
      long productId,
      long unitPrice,
      long deliveryFee,
      int supplyQuantity,
      int perMemberLimit,
      LocalDateTime startsAt,
      LocalDateTime endsAt) {
    KeyHolder kh = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO sales (
                    seller_id, product_id, title, category_id, unit_price,
                    supply_quantity, per_member_limit, held_quantity, sold_quantity,
                    starts_at, ends_at, delivery_fee, dispatch_notice
                  ) VALUES (?, ?, '만료테스트판매', ?, ?, ?, ?, 0, 0, ?, ?, ?, '영업일 2일 이내 출고')
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setLong(1, sellerId);
          ps.setLong(2, productId);
          ps.setLong(3, leafCategoryId);
          ps.setLong(4, unitPrice);
          ps.setInt(5, supplyQuantity);
          ps.setInt(6, perMemberLimit);
          ps.setObject(7, startsAt);
          ps.setObject(8, endsAt);
          ps.setLong(9, deliveryFee);
          return ps;
        },
        kh);
    long saleId = kh.getKey().longValue();
    createdSaleIds.add(saleId);
    return saleId;
  }
}
