package com.ssafy.market.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.order.domain.PaymentOperationRecoverySummary;
import com.ssafy.market.order.dto.request.CreateOrderRequest;
import com.ssafy.market.order.dto.request.CreateOrderReservationRequest;
import com.ssafy.market.order.dto.request.OrderAddressRequest;
import com.ssafy.market.order.dto.request.PaymentInterruptionRequest;
import com.ssafy.market.order.external.TossCancelResult;
import com.ssafy.market.order.external.TossPaymentClient;
import com.ssafy.market.order.external.TossPaymentLookupResult;
import com.ssafy.market.order.service.OrderPaymentResult;
import com.ssafy.market.order.service.OrderPaymentService;
import com.ssafy.market.order.service.OrderReservationResult;
import com.ssafy.market.order.service.OrderReservationService;
import com.ssafy.market.order.service.OrderResult;
import com.ssafy.market.order.service.OrderService;
import com.ssafy.market.order.service.PaymentOperationRecoveryService;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Explicit opt-in real MySQL 8.4 integration and concurrency verification for payment interruption,
 * result recheck, and server restart recovery (#148).
 *
 * <p>Run with: {@code ./mvnw -Dtest=PaymentRecoveryMySqlIT test}
 */
@SpringBootTest(
    properties = {
      "app.security.pii.require-key-on-startup=true",
      "app.security.pii.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.order.expiration.enabled=false",
      "app.payment.recovery.enabled=false"
    })
@ActiveProfiles("db")
class PaymentRecoveryMySqlIT {

  @Autowired private OrderReservationService orderReservationService;
  @Autowired private OrderService orderService;
  @Autowired private OrderPaymentService orderPaymentService;
  @Autowired private PaymentOperationRecoveryService recoveryService;
  @Autowired private JdbcTemplate jdbcTemplate;

  @MockitoBean private TossPaymentClient tossPaymentClient;

  private final List<Long> createdCategoryIds = new ArrayList<>();
  private final List<Long> createdMemberIds = new ArrayList<>();
  private final List<Long> createdProductIds = new ArrayList<>();
  private final List<Long> createdSaleIds = new ArrayList<>();

  private long leafCategoryId;
  private long sellerId;
  private long buyerAId;

  @BeforeEach
  void setUpBaseFixtures() {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    long parentCategoryId = insertCategory(null, "REC_IT_P_" + tag, "복구IT대분류");
    leafCategoryId = insertCategory(parentCategoryId, "REC_IT_L_" + tag, "복구IT품목");
    jdbcTemplate.update(
        """
        INSERT INTO category_certification_types (
          category_id, certification_type, number_required, lookup_supported,
          allow_cert_empty, allow_unsupported, match_required, guidance
        ) VALUES (?, 'SAFETY_CONFIRMATION', 1, 1, 0, 0, 1, 'IT 안내')
        """,
        leafCategoryId);

    sellerId = insertMember("rec-seller-" + tag, "SELLER");
    jdbcTemplate.update(
        """
        INSERT INTO seller_profiles (
          member_id, legal_name, birth_date_enc, postal_code, road_address_enc,
          detail_address_enc, display_name, store_url, introduction, customer_phone
        ) VALUES (?, '테스트판매자', NULL, '06236', 'enc-road', NULL, '테스트스토어', NULL, '소개글', '01012345678')
        """,
        sellerId);
    buyerAId = insertMember("rec-buyerA-" + tag, "MEMBER");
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
  void recoversExpiredInFlightApproveAfterServerRestartToPaidSold() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(10), now.plusHours(1));
    long orderId = createReadyOrder(saleId, buyerAId, 2);
    String paymentKey = "pk-restart-" + orderId;

    jdbcTemplate.update(
        "UPDATE orders SET payment_status = 'APPROVING', payment_key = ? WHERE id = ?",
        paymentKey,
        orderId);
    insertExpiredInFlightApproveOperation(orderId, now);

    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(paymentKey, now.plusSeconds(1)));

    PaymentOperationRecoverySummary summary = recoveryService.recoverPendingOperations();

    assertThat(summary.scannedOperations()).isGreaterThanOrEqualTo(1);
    assertThat(summary.convergedOperations()).isGreaterThanOrEqualTo(1);

    Map<String, Object> orderRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state, paid_at FROM orders WHERE id = ?",
            orderId);
    assertThat(orderRow.get("status")).isEqualTo("PAID");
    assertThat(orderRow.get("payment_status")).isEqualTo("SUCCEEDED");
    assertThat(orderRow.get("allocation_state")).isEqualTo("SOLD");
    assertThat(orderRow.get("paid_at")).isNotNull();

    String opStatus =
        jdbcTemplate.queryForObject(
            "SELECT status FROM payment_operations WHERE order_id = ? AND kind = 'APPROVE'",
            String.class,
            orderId);
    assertThat(opStatus).isEqualTo("SUCCEEDED");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 2, 0, 2);
  }

  @Test
  void concurrentWorkerAndRecheckCallExternalLookupOnlyOnceViaLeaseClaim() throws Exception {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(10), now.plusHours(1));
    long orderId = createReadyOrder(saleId, buyerAId, 2);
    String paymentKey = "pk-concurrent-" + orderId;

    jdbcTemplate.update(
        "UPDATE orders SET payment_status = 'APPROVING', payment_key = ? WHERE id = ?",
        paymentKey,
        orderId);
    insertExpiredInFlightApproveOperation(orderId, now);

    when(tossPaymentClient.lookupPayment(any()))
        .thenAnswer(inv -> {
          Thread.sleep(150);
          return TossPaymentLookupResult.approved(paymentKey, now.plusSeconds(1));
        });

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      Future<PaymentOperationRecoverySummary> workerFuture =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            return recoveryService.recoverPendingOperations();
          });
      Future<OrderPaymentResult> recheckFuture =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            return orderPaymentService.recheckPaymentResult(buyerAId, String.valueOf(orderId));
          });

      ready.await();
      start.countDown();

      workerFuture.get();
      recheckFuture.get();
    } finally {
      pool.shutdownNow();
    }

    verify(tossPaymentClient, times(1)).lookupPayment(any());

    Map<String, Object> orderRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?", orderId);
    assertThat(orderRow.get("status")).isEqualTo("PAID");
    assertThat(orderRow.get("payment_status")).isEqualTo("SUCCEEDED");
    assertThat(orderRow.get("allocation_state")).isEqualTo("SOLD");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 2, 0, 2);
  }

  @Test
  void interruptionKeepsHeldOnUnknownThenFailsAndReleasesOnceOnNotApproved() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(10), now.plusHours(1));
    long orderId = createReadyOrder(saleId, buyerAId, 2);

    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.unknown("HTTP_500"))
        .thenReturn(TossPaymentLookupResult.notApproved("NOT_FOUND_PAYMENT"));

    OrderPaymentResult unknownResult =
        orderPaymentService.handlePaymentInterruption(
            buyerAId, String.valueOf(orderId), new PaymentInterruptionRequest("USER_CANCEL"));
    assertThat(unknownResult.pending()).isTrue();
    assertThat(unknownResult.response().result()).isEqualTo("CHECK_REQUIRED");

    Map<String, Object> keptRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?", orderId);
    assertThat(keptRow.get("status")).isEqualTo("PAYMENT_PENDING");
    assertThat(keptRow.get("payment_status")).isEqualTo("READY");
    assertThat(keptRow.get("allocation_state")).isEqualTo("HELD");
    assertSaleAndMemberCounts(saleId, buyerAId, 2, 0, 2, 0);

    OrderPaymentResult failedResult =
        orderPaymentService.handlePaymentInterruption(
            buyerAId, String.valueOf(orderId), new PaymentInterruptionRequest("USER_CANCEL"));
    assertThat(failedResult.pending()).isFalse();
    assertThat(failedResult.response().order().status()).isEqualTo("FAILED");

    Map<String, Object> failedRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?", orderId);
    assertThat(failedRow.get("status")).isEqualTo("FAILED");
    assertThat(failedRow.get("payment_status")).isEqualTo("FAILED");
    assertThat(failedRow.get("allocation_state")).isEqualTo("RELEASED");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  @Test
  void convergesLateApprovalToSystemCancelAndReleasesHeldOnce() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(60), now.plusHours(1));
    long orderId = createReadyOrder(saleId, buyerAId, 2);
    String paymentKey = "pk-late-" + orderId;

    LocalDateTime pastCreatedAt = now.minusMinutes(31);
    LocalDateTime pastExpiresAt = now.minusMinutes(1);
    jdbcTemplate.update(
        "UPDATE orders SET created_at = ?, expires_at = ?, payment_status = 'APPROVING', payment_key = ? WHERE id = ?",
        pastCreatedAt,
        pastExpiresAt,
        paymentKey,
        orderId);
    insertExpiredInFlightApproveOperation(orderId, now);

    // 1st worker run: late approval -> PAID / CANCELLING + enqueue CANCEL(SYSTEM_LATE_APPROVAL)
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(paymentKey, pastExpiresAt.plusSeconds(10)));

    recoveryService.recoverPendingOperations();

    Map<String, Object> cancellingRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state, cancel_origin FROM orders WHERE id = ?",
            orderId);
    assertThat(cancellingRow.get("status")).isEqualTo("PAID");
    assertThat(cancellingRow.get("payment_status")).isEqualTo("CANCELLING");
    assertThat(cancellingRow.get("allocation_state")).isEqualTo("HELD");
    assertThat(cancellingRow.get("cancel_origin")).isEqualTo("SYSTEM_LATE_APPROVAL");

    Map<String, Object> cancelOpRow =
        jdbcTemplate.queryForMap(
            "SELECT origin, status FROM payment_operations WHERE order_id = ? AND kind = 'CANCEL'",
            orderId);
    assertThat(cancelOpRow.get("origin")).isEqualTo("SYSTEM_LATE_APPROVAL");
    assertThat(cancelOpRow.get("status")).isEqualTo("PENDING");
    assertSaleAndMemberCounts(saleId, buyerAId, 2, 0, 2, 0);

    // 2nd worker run: lookup APPROVED -> cancelPayment CANCELLED -> CANCELLED/RELEASED
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(paymentKey, pastExpiresAt.plusSeconds(10)));
    when(tossPaymentClient.cancelPayment(any()))
        .thenReturn(TossCancelResult.cancelled(currentUtcNow()));

    recoveryService.recoverPendingOperations();

    Map<String, Object> cancelledRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?", orderId);
    assertThat(cancelledRow.get("status")).isEqualTo("CANCELLED");
    assertThat(cancelledRow.get("payment_status")).isEqualTo("CANCELLED");
    assertThat(cancelledRow.get("allocation_state")).isEqualTo("RELEASED");

    String finalCancelOpStatus =
        jdbcTemplate.queryForObject(
            "SELECT status FROM payment_operations WHERE order_id = ? AND kind = 'CANCEL'",
            String.class,
            orderId);
    assertThat(finalCancelOpStatus).isEqualTo("SUCCEEDED");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  @Test
  void doesNotMiscancelWhenActualApprovalWasBeforeExpiresAtDespiteLateResponse() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(60), now.plusHours(1));
    long orderId = createReadyOrder(saleId, buyerAId, 2);
    String paymentKey = "pk-on-time-delayed-" + orderId;

    LocalDateTime pastCreatedAt = now.minusMinutes(31);
    LocalDateTime pastExpiresAt = now.minusMinutes(1);
    jdbcTemplate.update(
        "UPDATE orders SET created_at = ?, expires_at = ?, payment_status = 'APPROVING', payment_key = ? WHERE id = ?",
        pastCreatedAt,
        pastExpiresAt,
        paymentKey,
        orderId);
    insertExpiredInFlightApproveOperation(orderId, now);

    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(paymentKey, pastExpiresAt.minusSeconds(1)));

    recoveryService.recoverPendingOperations();

    Map<String, Object> orderRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state, paid_at FROM orders WHERE id = ?",
            orderId);
    assertThat(orderRow.get("status")).isEqualTo("PAID");
    assertThat(orderRow.get("payment_status")).isEqualTo("SUCCEEDED");
    assertThat(orderRow.get("allocation_state")).isEqualTo("SOLD");
    assertThat(orderRow.get("paid_at")).isNotNull();
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 2, 0, 2);
  }

  @Test
  void recoversPostReleaseApprovalOnExpiredOrderViaRecheckAndNeverDoubleReleasesInventory() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(60), now.plusHours(1));
    long orderId = createReadyOrder(saleId, buyerAId, 2);
    String paymentKey = "pk-post-release-" + orderId;

    jdbcTemplate.update(
        """
        UPDATE orders
        SET created_at = ?, expires_at = ?, status = 'EXPIRED', payment_status = 'FAILED',
            allocation_state = 'RELEASED'
        WHERE id = ?
        """,
        now.minusMinutes(31),
        now.minusMinutes(1),
        orderId);
    jdbcTemplate.update(
        "UPDATE sales SET held_quantity = 0, sold_quantity = 0 WHERE id = ?", saleId);
    jdbcTemplate.update(
        "UPDATE sale_member_usage SET held_quantity = 0, paid_quantity = 0 WHERE sale_id = ? AND member_id = ?",
        saleId,
        buyerAId);
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);

    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(paymentKey, now.minusSeconds(10)));

    OrderPaymentResult recheckResult =
        orderPaymentService.recheckPaymentResult(buyerAId, String.valueOf(orderId));
    assertThat(recheckResult.pending()).isTrue();
    assertThat(recheckResult.response().result()).isEqualTo("CHECK_REQUIRED");

    Map<String, Object> cancellingRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state, cancel_origin FROM orders WHERE id = ?",
            orderId);
    assertThat(cancellingRow.get("status")).isEqualTo("PAID");
    assertThat(cancellingRow.get("payment_status")).isEqualTo("CANCELLING");
    assertThat(cancellingRow.get("allocation_state")).isEqualTo("RELEASED");
    assertThat(cancellingRow.get("cancel_origin")).isEqualTo("SYSTEM_LATE_APPROVAL");

    Map<String, Object> cancelOpRow =
        jdbcTemplate.queryForMap(
            "SELECT origin, status FROM payment_operations WHERE order_id = ? AND kind = 'CANCEL'",
            orderId);
    assertThat(cancelOpRow.get("origin")).isEqualTo("SYSTEM_LATE_APPROVAL");
    assertThat(cancelOpRow.get("status")).isEqualTo("PENDING");

    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(paymentKey, now.minusSeconds(10)));
    when(tossPaymentClient.cancelPayment(any()))
        .thenReturn(TossCancelResult.cancelled(currentUtcNow()));

    recoveryService.recoverPendingOperations();

    Map<String, Object> cancelledRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state, cancel_origin FROM orders WHERE id = ?",
            orderId);
    assertThat(cancelledRow.get("status")).isEqualTo("CANCELLED");
    assertThat(cancelledRow.get("payment_status")).isEqualTo("CANCELLED");
    assertThat(cancelledRow.get("allocation_state")).isEqualTo("RELEASED");
    assertThat(cancelledRow.get("cancel_origin")).isEqualTo("SYSTEM_LATE_APPROVAL");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  @Test
  void preservesLateApprovalOriginOnSystemCancelRejectedAndAllowsExplicitBuyerRetryCancel() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(60), now.plusHours(1));
    long orderId = createReadyOrder(saleId, buyerAId, 2);
    String paymentKey = "pk-late-reject-" + orderId;

    LocalDateTime pastCreatedAt = now.minusMinutes(31);
    LocalDateTime pastExpiresAt = now.minusMinutes(1);
    jdbcTemplate.update(
        """
        UPDATE orders
        SET created_at = ?, expires_at = ?, status = 'PAID', payment_status = 'CANCELLING',
            allocation_state = 'HELD', cancel_origin = 'SYSTEM_LATE_APPROVAL',
            payment_key = ?, paid_at = ?
        WHERE id = ?
        """,
        pastCreatedAt,
        pastExpiresAt,
        paymentKey,
        pastExpiresAt.plusSeconds(10),
        orderId);
    jdbcTemplate.update(
        """
        INSERT INTO payment_operations (
          order_id, kind, origin, request_id, idempotency_key,
          status, attempt_count, next_check_at, created_at, updated_at
        ) VALUES (?, 'CANCEL', 'SYSTEM_LATE_APPROVAL', ?, ?, 'PENDING', 0, ?, ?, ?)
        """,
        orderId,
        UUID.randomUUID().toString(),
        "cancel-late-" + UUID.randomUUID(),
        now,
        now,
        now);

    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(paymentKey, pastExpiresAt.plusSeconds(10)));
    when(tossPaymentClient.cancelPayment(any()))
        .thenReturn(TossCancelResult.rejected("NOT_CANCELABLE_PAYMENT"));

    recoveryService.recoverPendingOperations();

    Map<String, Object> restoredRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state, cancel_origin FROM orders WHERE id = ?",
            orderId);
    assertThat(restoredRow.get("status")).isEqualTo("PAID");
    assertThat(restoredRow.get("payment_status")).isEqualTo("SUCCEEDED");
    assertThat(restoredRow.get("allocation_state")).isEqualTo("HELD");
    assertThat(restoredRow.get("cancel_origin")).isEqualTo("SYSTEM_LATE_APPROVAL");

    String sysOpStatus =
        jdbcTemplate.queryForObject(
            "SELECT status FROM payment_operations WHERE order_id = ? AND kind = 'CANCEL' AND origin = 'SYSTEM_LATE_APPROVAL'",
            String.class,
            orderId);
    assertThat(sysOpStatus).isEqualTo("FAILED");
    assertThat(orderService.getMyOrderDetail(buyerAId, String.valueOf(orderId)).canCancel())
        .isTrue();

    when(tossPaymentClient.cancelPayment(any()))
        .thenReturn(TossCancelResult.cancelled(currentUtcNow()));

    OrderPaymentResult buyerCancelResult =
        orderPaymentService.cancelOrder(buyerAId, String.valueOf(orderId));
    assertThat(buyerCancelResult.pending()).isFalse();
    assertThat(buyerCancelResult.response().result()).isEqualTo("CANCELLED");

    Map<String, Object> cancelledRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state, cancel_origin FROM orders WHERE id = ?",
            orderId);
    assertThat(cancelledRow.get("status")).isEqualTo("CANCELLED");
    assertThat(cancelledRow.get("payment_status")).isEqualTo("CANCELLED");
    assertThat(cancelledRow.get("allocation_state")).isEqualTo("RELEASED");
    assertThat(cancelledRow.get("cancel_origin")).isEqualTo("SYSTEM_LATE_APPROVAL");

    String buyerOpStatus =
        jdbcTemplate.queryForObject(
            "SELECT status FROM payment_operations WHERE order_id = ? AND kind = 'CANCEL' AND origin = 'BUYER'",
            String.class,
            orderId);
    assertThat(buyerOpStatus).isEqualTo("SUCCEEDED");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  @Test
  void recoversLateApprovalCancelAfterUnknownAndRestartAndConcurrentWorkerRace() throws Exception {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(60), now.plusHours(1));
    long orderId = createReadyOrder(saleId, buyerAId, 2);
    String paymentKey = "pk-late-race-" + orderId;

    LocalDateTime pastCreatedAt = now.minusMinutes(31);
    LocalDateTime pastExpiresAt = now.minusMinutes(1);
    jdbcTemplate.update(
        """
        UPDATE orders
        SET created_at = ?, expires_at = ?, status = 'PAID', payment_status = 'CANCELLING',
            allocation_state = 'HELD', cancel_origin = 'SYSTEM_LATE_APPROVAL',
            payment_key = ?, paid_at = ?
        WHERE id = ?
        """,
        pastCreatedAt,
        pastExpiresAt,
        paymentKey,
        pastExpiresAt.plusSeconds(10),
        orderId);
    jdbcTemplate.update(
        """
        INSERT INTO payment_operations (
          order_id, kind, origin, request_id, idempotency_key,
          status, attempt_count, next_check_at, created_at, updated_at
        ) VALUES (?, 'CANCEL', 'SYSTEM_LATE_APPROVAL', ?, ?, 'PENDING', 0, ?, ?, ?)
        """,
        orderId,
        UUID.randomUUID().toString(),
        "cancel-late-race-" + UUID.randomUUID(),
        now,
        now,
        now);

    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(paymentKey, pastExpiresAt.plusSeconds(10)));
    when(tossPaymentClient.cancelPayment(any())).thenReturn(TossCancelResult.unknown("HTTP_500"));

    recoveryService.recoverPendingOperations();

    Map<String, Object> unknownRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?", orderId);
    assertThat(unknownRow.get("status")).isEqualTo("PAID");
    assertThat(unknownRow.get("payment_status")).isEqualTo("CANCEL_UNKNOWN");
    assertThat(unknownRow.get("allocation_state")).isEqualTo("HELD");

    // Simulate server restart leaving an expired IN_FLIGHT lease
    jdbcTemplate.update(
        "UPDATE payment_operations SET status = 'IN_FLIGHT', lease_until = ?, next_check_at = ? WHERE order_id = ? AND kind = 'CANCEL'",
        now.minusSeconds(10),
        now.minusSeconds(5),
        orderId);
    clearInvocations(tossPaymentClient);

    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(paymentKey, pastExpiresAt.plusSeconds(10)));
    when(tossPaymentClient.cancelPayment(any()))
        .thenAnswer(inv -> {
          Thread.sleep(150);
          return TossCancelResult.cancelled(currentUtcNow());
        });

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      Future<PaymentOperationRecoverySummary> worker1 =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            return recoveryService.recoverPendingOperations();
          });
      Future<PaymentOperationRecoverySummary> worker2 =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            return recoveryService.recoverPendingOperations();
          });
      ready.await();
      start.countDown();
      worker1.get();
      worker2.get();
    } finally {
      pool.shutdownNow();
    }

    verify(tossPaymentClient, times(1)).cancelPayment(any());

    Map<String, Object> cancelledRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?", orderId);
    assertThat(cancelledRow.get("status")).isEqualTo("CANCELLED");
    assertThat(cancelledRow.get("payment_status")).isEqualTo("CANCELLED");
    assertThat(cancelledRow.get("allocation_state")).isEqualTo("RELEASED");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  private long createReadyOrder(long saleId, long buyerId, int quantity) {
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
    return Long.parseLong(order.response().order().id());
  }

  private void insertExpiredInFlightApproveOperation(long orderId, LocalDateTime now) {
    LocalDateTime createdAt = now.minusSeconds(30);
    jdbcTemplate.update(
        """
        INSERT INTO payment_operations (
          order_id, kind, origin, request_id, idempotency_key,
          status, attempt_count, next_check_at, lease_until, created_at, updated_at
        ) VALUES (?, 'APPROVE', 'BUYER', ?, ?, 'IN_FLIGHT', 1, ?, ?, ?, ?)
        """,
        orderId,
        UUID.randomUUID().toString(),
        "idem-" + UUID.randomUUID(),
        now.minusSeconds(5),
        now.minusSeconds(10),
        createdAt,
        createdAt);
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
    String nickname = ("r" + suffix.replaceAll("[^a-zA-Z0-9]", "")).substring(0, 12);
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
                  ) VALUES (?, ?, '복구테스트판매', ?, ?, ?, ?, 0, 0, ?, ?, ?, '영업일 2일 이내 출고')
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
