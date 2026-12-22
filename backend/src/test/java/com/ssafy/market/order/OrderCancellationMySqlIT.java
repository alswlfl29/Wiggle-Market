package com.ssafy.market.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.order.dto.request.ConfirmPaymentRequest;
import com.ssafy.market.order.dto.request.CreateOrderRequest;
import com.ssafy.market.order.dto.request.CreateOrderReservationRequest;
import com.ssafy.market.order.dto.request.OrderAddressRequest;
import com.ssafy.market.order.external.TossCancelResult;
import com.ssafy.market.order.external.TossConfirmResult;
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
 * Explicit opt-in real MySQL 8.4 integration and concurrency verification for buyer order
 * cancellation (#157).
 *
 * <p>Run with: {@code ./mvnw -Dtest=OrderCancellationMySqlIT test}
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
class OrderCancellationMySqlIT {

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
    long parentCategoryId = insertCategory(null, "CAN_IT_P_" + tag, "취소IT대분류");
    leafCategoryId = insertCategory(parentCategoryId, "CAN_IT_L_" + tag, "취소IT품목");
    jdbcTemplate.update(
        """
        INSERT INTO category_certification_types (
          category_id, certification_type, number_required, lookup_supported,
          allow_cert_empty, allow_unsupported, match_required, guidance
        ) VALUES (?, 'SAFETY_CONFIRMATION', 1, 1, 0, 0, 1, 'IT 안내')
        """,
        leafCategoryId);

    sellerId = insertMember("can-seller-" + tag, "SELLER");
    jdbcTemplate.update(
        """
        INSERT INTO seller_profiles (
          member_id, legal_name, birth_date_enc, postal_code, road_address_enc,
          detail_address_enc, display_name, store_url, introduction, customer_phone
        ) VALUES (?, '테스트판매자', NULL, '06236', 'enc-road', NULL, '테스트스토어', NULL, '소개글', '01012345678')
        """,
        sellerId);
    buyerAId = insertMember("can-buyerA-" + tag, "MEMBER");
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
  void cancelsPaidOrderEvenAfterSaleEndsAndRestoresAllocationOnce() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(20), now.plusHours(1));
    OrderResult order = createOrder(saleId, buyerAId, 2);
    long orderId = Long.parseLong(order.response().order().id());
    String orderNumber = order.response().order().orderNumber();
    String paymentKey = "pk-cancel-ended-" + orderId;

    when(tossPaymentClient.confirmPayment(any())).thenReturn(TossConfirmResult.approved(now));
    orderPaymentService.confirmPayment(
        buyerAId,
        String.valueOf(orderId),
        new ConfirmPaymentRequest(orderNumber, paymentKey, 23_000L));
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 2, 0, 2);

    // Move sale ends_at into the past before cancellation
    jdbcTemplate.update("UPDATE sales SET ends_at = ? WHERE id = ?", now.minusMinutes(1), saleId);
    when(tossPaymentClient.cancelPayment(any()))
        .thenReturn(TossCancelResult.cancelled(currentUtcNow()));

    OrderPaymentResult cancelled =
        orderPaymentService.cancelOrder(buyerAId, String.valueOf(orderId));

    assertThat(cancelled.pending()).isFalse();
    assertThat(cancelled.response().result()).isEqualTo("CANCELLED");
    assertThat(cancelled.response().order().status()).isEqualTo("CANCELLED");
    assertThat(cancelled.response().order().allocationState()).isEqualTo("RELEASED");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  @Test
  void cancelsZeroChargeOrderWithoutExternalCallAndIsIdempotentOnReplay() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId = insertSale(productId, 0L, 0L, 5, 5, now.minusMinutes(10), now.plusHours(1));
    OrderResult order = createOrder(saleId, buyerAId, 2);
    long orderId = Long.parseLong(order.response().order().id());
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 2, 0, 2);

    OrderPaymentResult first = orderPaymentService.cancelOrder(buyerAId, String.valueOf(orderId));
    OrderPaymentResult replay = orderPaymentService.cancelOrder(buyerAId, String.valueOf(orderId));

    assertThat(first.pending()).isFalse();
    assertThat(first.response().result()).isEqualTo("CANCELLED");
    assertThat(replay.pending()).isFalse();
    assertThat(replay.response().result()).isEqualTo("CANCELLED");
    verify(tossPaymentClient, times(0)).cancelPayment(any());
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  @Test
  void concurrentCancelRequestsCallExternalCancelOnceAndRestoreAllocationOnce() throws Exception {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(10), now.plusHours(1));
    OrderResult order = createOrder(saleId, buyerAId, 2);
    long orderId = Long.parseLong(order.response().order().id());
    String orderNumber = order.response().order().orderNumber();
    String paymentKey = "pk-cancel-concurrent-" + orderId;

    when(tossPaymentClient.confirmPayment(any())).thenReturn(TossConfirmResult.approved(now));
    orderPaymentService.confirmPayment(
        buyerAId,
        String.valueOf(orderId),
        new ConfirmPaymentRequest(orderNumber, paymentKey, 23_000L));

    when(tossPaymentClient.cancelPayment(any()))
        .thenAnswer(inv -> {
          Thread.sleep(150);
          return TossCancelResult.cancelled(currentUtcNow());
        });

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      Future<OrderPaymentResult> f1 =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            return orderPaymentService.cancelOrder(buyerAId, String.valueOf(orderId));
          });
      Future<OrderPaymentResult> f2 =
          pool.submit(() -> {
            ready.countDown();
            start.await();
            return orderPaymentService.cancelOrder(buyerAId, String.valueOf(orderId));
          });

      ready.await();
      start.countDown();

      f1.get();
      f2.get();
    } finally {
      pool.shutdownNow();
    }

    verify(tossPaymentClient, times(1)).cancelPayment(any());
    Map<String, Object> orderRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?", orderId);
    assertThat(orderRow.get("status")).isEqualTo("CANCELLED");
    assertThat(orderRow.get("payment_status")).isEqualTo("CANCELLED");
    assertThat(orderRow.get("allocation_state")).isEqualTo("RELEASED");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  @Test
  void restoresPaidStateOnRejectedCancelAndAllowsExplicitRetryToSucceed() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(10), now.plusHours(1));
    OrderResult order = createOrder(saleId, buyerAId, 2);
    long orderId = Long.parseLong(order.response().order().id());
    String orderNumber = order.response().order().orderNumber();
    String paymentKey = "pk-cancel-reject-" + orderId;

    when(tossPaymentClient.confirmPayment(any())).thenReturn(TossConfirmResult.approved(now));
    orderPaymentService.confirmPayment(
        buyerAId,
        String.valueOf(orderId),
        new ConfirmPaymentRequest(orderNumber, paymentKey, 23_000L));

    when(tossPaymentClient.cancelPayment(any()))
        .thenReturn(TossCancelResult.rejected("TEMPORARY_REJECT"))
        .thenReturn(TossCancelResult.cancelled(currentUtcNow()));

    OrderPaymentResult rejected =
        orderPaymentService.cancelOrder(buyerAId, String.valueOf(orderId));
    assertThat(rejected.pending()).isFalse();
    assertThat(rejected.response().result()).isEqualTo("CONFIRMED");

    Map<String, Object> restoredRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state, cancel_origin FROM orders WHERE id = ?",
            orderId);
    assertThat(restoredRow.get("status")).isEqualTo("PAID");
    assertThat(restoredRow.get("payment_status")).isEqualTo("SUCCEEDED");
    assertThat(restoredRow.get("allocation_state")).isEqualTo("SOLD");
    assertThat(restoredRow.get("cancel_origin")).isNull();
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 2, 0, 2);

    OrderPaymentResult retried = orderPaymentService.cancelOrder(buyerAId, String.valueOf(orderId));
    assertThat(retried.pending()).isFalse();
    assertThat(retried.response().result()).isEqualTo("CANCELLED");

    Integer cancelOpCount =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM payment_operations WHERE order_id = ? AND kind = 'CANCEL'",
            Integer.class,
            orderId);
    assertThat(cancelOpCount).isEqualTo(2);
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  @Test
  void marksCancelUnknownThenConvergesToCancelledViaRecheckPaymentResult() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(10), now.plusHours(1));
    OrderResult order = createOrder(saleId, buyerAId, 2);
    long orderId = Long.parseLong(order.response().order().id());
    String orderNumber = order.response().order().orderNumber();
    String paymentKey = "pk-cancel-unknown-" + orderId;

    when(tossPaymentClient.confirmPayment(any())).thenReturn(TossConfirmResult.approved(now));
    orderPaymentService.confirmPayment(
        buyerAId,
        String.valueOf(orderId),
        new ConfirmPaymentRequest(orderNumber, paymentKey, 23_000L));

    when(tossPaymentClient.cancelPayment(any())).thenReturn(TossCancelResult.unknown("HTTP_500"));
    OrderPaymentResult unknown = orderPaymentService.cancelOrder(buyerAId, String.valueOf(orderId));
    assertThat(unknown.pending()).isTrue();
    assertThat(unknown.response().result()).isEqualTo("CHECK_REQUIRED");

    Map<String, Object> unknownRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?", orderId);
    assertThat(unknownRow.get("status")).isEqualTo("PAID");
    assertThat(unknownRow.get("payment_status")).isEqualTo("CANCEL_UNKNOWN");
    assertThat(unknownRow.get("allocation_state")).isEqualTo("SOLD");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 2, 0, 2);

    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.cancelled(paymentKey, now, currentUtcNow()));

    OrderPaymentResult rechecked =
        orderPaymentService.recheckPaymentResult(buyerAId, String.valueOf(orderId));
    assertThat(rechecked.pending()).isFalse();
    assertThat(rechecked.response().result()).isEqualTo("CANCELLED");

    Map<String, Object> cancelledRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?", orderId);
    assertThat(cancelledRow.get("status")).isEqualTo("CANCELLED");
    assertThat(cancelledRow.get("payment_status")).isEqualTo("CANCELLED");
    assertThat(cancelledRow.get("allocation_state")).isEqualTo("RELEASED");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  @Test
  void cancelledOrderDoesNotRevertOnConfirmReplayOrApproveOperationRecovery() {
    long productId = insertValidProduct();
    LocalDateTime now = currentUtcNow();
    long saleId =
        insertSale(productId, 10_000L, 3_000L, 5, 5, now.minusMinutes(10), now.plusHours(1));
    OrderResult order = createOrder(saleId, buyerAId, 2);
    long orderId = Long.parseLong(order.response().order().id());
    String orderNumber = order.response().order().orderNumber();
    String paymentKey = "pk-cancel-race-" + orderId;

    when(tossPaymentClient.confirmPayment(any())).thenReturn(TossConfirmResult.approved(now));
    orderPaymentService.confirmPayment(
        buyerAId,
        String.valueOf(orderId),
        new ConfirmPaymentRequest(orderNumber, paymentKey, 23_000L));

    when(tossPaymentClient.cancelPayment(any()))
        .thenReturn(TossCancelResult.cancelled(currentUtcNow()));
    orderPaymentService.cancelOrder(buyerAId, String.valueOf(orderId));

    // (a) confirmPayment replay on CANCELLED order
    OrderPaymentResult confirmReplay =
        orderPaymentService.confirmPayment(
            buyerAId,
            String.valueOf(orderId),
            new ConfirmPaymentRequest(orderNumber, paymentKey, 23_000L));
    assertThat(confirmReplay.pending()).isFalse();
    assertThat(confirmReplay.response().result()).isEqualTo("CANCELLED");

    // (b) residual APPROVE operation recovered with APPROVED lookup
    long residualApproveOpId = insertExpiredInFlightApproveOperation(orderId, now);
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(paymentKey, now));
    recoveryService.recoverOperationById(residualApproveOpId);

    Map<String, Object> finalRow =
        jdbcTemplate.queryForMap(
            "SELECT status, payment_status, allocation_state FROM orders WHERE id = ?", orderId);
    assertThat(finalRow.get("status")).isEqualTo("CANCELLED");
    assertThat(finalRow.get("payment_status")).isEqualTo("CANCELLED");
    assertThat(finalRow.get("allocation_state")).isEqualTo("RELEASED");
    assertSaleAndMemberCounts(saleId, buyerAId, 0, 0, 0, 0);
  }

  private OrderResult createOrder(long saleId, long buyerId, int quantity) {
    OrderReservationResult reserved =
        orderReservationService.createReservation(
            buyerId,
            new CreateOrderReservationRequest(
                UUID.randomUUID().toString(), String.valueOf(saleId), quantity));
    return orderService.createOrder(
        buyerId,
        new CreateOrderRequest(
            UUID.randomUUID().toString(),
            String.valueOf(reserved.reservation().id()),
            String.valueOf(saleId),
            quantity,
            sampleAddress(),
            true));
  }

  private long insertExpiredInFlightApproveOperation(long orderId, LocalDateTime now) {
    LocalDateTime createdAt = now.minusSeconds(30);
    KeyHolder kh = new GeneratedKeyHolder();
    jdbcTemplate.update(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  """
                  INSERT INTO payment_operations (
                    order_id, kind, origin, request_id, idempotency_key,
                    status, attempt_count, next_check_at, lease_until, created_at, updated_at
                  ) VALUES (?, 'APPROVE', 'BUYER', ?, ?, 'IN_FLIGHT', 1, ?, ?, ?, ?)
                  """,
                  Statement.RETURN_GENERATED_KEYS);
          ps.setLong(1, orderId);
          ps.setString(2, UUID.randomUUID().toString());
          ps.setString(3, "idem-" + UUID.randomUUID());
          ps.setObject(4, now.minusSeconds(5));
          ps.setObject(5, now.minusSeconds(10));
          ps.setObject(6, createdAt);
          ps.setObject(7, createdAt);
          return ps;
        },
        kh);
    return kh.getKey().longValue();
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
    String nickname = ("c" + suffix.replaceAll("[^a-zA-Z0-9]", "")).substring(0, 12);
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
                  ) VALUES (?, ?, '취소테스트판매', ?, ?, ?, ?, 0, 0, ?, ?, ?, '영업일 2일 이내 출고')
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
