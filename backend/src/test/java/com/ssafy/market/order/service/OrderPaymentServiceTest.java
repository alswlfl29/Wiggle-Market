package com.ssafy.market.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.crypto.AesGcmPiiCipher;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.meta.mapper.CategoryPolicyMapper;
import com.ssafy.market.order.domain.NewPaymentOperation;
import com.ssafy.market.order.domain.OrderAllocationState;
import com.ssafy.market.order.domain.OrderPaymentOperationSummary;
import com.ssafy.market.order.domain.OrderRecord;
import com.ssafy.market.order.domain.OrderSaleLockTarget;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.PaymentOperationRecord;
import com.ssafy.market.order.domain.PaymentProvider;
import com.ssafy.market.order.domain.PaymentStatus;
import com.ssafy.market.order.domain.SaleMemberUsage;
import com.ssafy.market.order.dto.request.ConfirmPaymentRequest;
import com.ssafy.market.order.dto.request.PaymentInterruptionRequest;
import com.ssafy.market.order.dto.response.PaymentSessionResponse;
import com.ssafy.market.order.error.OrderErrorCode;
import com.ssafy.market.order.external.TossCancelCommand;
import com.ssafy.market.order.external.TossCancelResult;
import com.ssafy.market.order.external.TossConfirmCommand;
import com.ssafy.market.order.external.TossConfirmResult;
import com.ssafy.market.order.external.TossPaymentClient;
import com.ssafy.market.order.external.TossPaymentLookupResult;
import com.ssafy.market.order.mapper.OrderMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OrderPaymentServiceTest {

  private static final String TEST_PII_KEY =
      Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
  private static final Instant FIXED_NOW = Instant.parse("2026-12-14T01:05:00Z");
  private static final LocalDateTime NOW_UTC = LocalDateTime.of(2026, 12, 14, 1, 5, 0);
  private static final LocalDateTime CREATED_UTC = LocalDateTime.of(2026, 12, 14, 1, 0, 0);
  private static final LocalDateTime EXPIRES_UTC = LocalDateTime.of(2026, 12, 14, 1, 30, 0);
  private static final String ORDER_NUMBER = "TEST-20261214-000901";
  private static final String PAYMENT_KEY = "test_payment_key_demo_901";

  @Mock private OrderMapper orderMapper;
  @Mock private CategoryPolicyMapper categoryPolicyMapper;
  @Mock private TossPaymentClient tossPaymentClient;

  private PiiCipher piiCipher;
  private OrderPaymentService orderPaymentService;
  private AtomicBoolean inTransaction;
  private List<String> executionLog;

  @BeforeEach
  void setUp() {
    piiCipher = new AesGcmPiiCipher(TEST_PII_KEY, true);
    PiiViewMapper piiViewMapper = new PiiViewMapper(piiCipher);
    JsonMapper jsonMapper = JsonMapper.builder().build();
    OrderProductSnapshotBuilder snapshotBuilder =
        new OrderProductSnapshotBuilder(jsonMapper, piiViewMapper);
    Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    inTransaction = new AtomicBoolean(false);
    executionLog = new ArrayList<>();
    TransactionOperations trackingTx =
        new TransactionOperations() {
          @Override
          public <T> T execute(TransactionCallback<T> action) throws TransactionException {
            executionLog.add("TX_BEGIN");
            inTransaction.set(true);
            try {
              T result = action.doInTransaction(new SimpleTransactionStatus());
              executionLog.add("TX_COMMIT");
              return result;
            } finally {
              inTransaction.set(false);
            }
          }
        };

    OrderService orderService =
        new OrderService(
            orderMapper,
            categoryPolicyMapper,
            snapshotBuilder,
            piiCipher,
            piiViewMapper,
            trackingTx,
            clock);

    orderPaymentService =
        new OrderPaymentService(
            orderMapper, orderService, snapshotBuilder, tossPaymentClient, trackingTx, clock);
  }

  @Test
  void returnsPaymentSessionForValidReadyTossOrder() {
    OrderRecord readyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            EXPIRES_UTC,
            null);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(readyOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());

    PaymentSessionResponse session = orderPaymentService.getPaymentSession(7L, "901");

    assertThat(session.orderId()).isEqualTo("901");
    assertThat(session.orderNumber()).isEqualTo(ORDER_NUMBER);
    assertThat(session.orderName()).isEqualTo("아기 블록 기본 세트");
    assertThat(session.amount()).isEqualTo(27_000L);
    assertThat(session.currency()).isEqualTo("KRW");
    assertThat(session.provider()).isEqualTo("TOSS_TEST");
    assertThat(session.successPath()).isEqualTo("/orders/901/payment/success");
    assertThat(session.failPath()).isEqualTo("/orders/901/payment/fail");
    assertThat(session.expiresAt()).isEqualTo("2026-12-14T01:30:00.000000Z");
  }

  @Test
  void rejectsPaymentSessionForZeroChargeInProgressExpiredAndNonReadyOrders() {
    // 0-won NO_CHARGE -> 409 STATE_CONFLICT
    OrderRecord noChargeOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.NO_CHARGE,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            0L,
            null,
            EXPIRES_UTC,
            CREATED_UTC);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(noChargeOrder));
    assertThatThrownBy(() -> orderPaymentService.getPaymentSession(7L, "901"))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.STATE_CONFLICT);

    // APPROVING -> 409 PAYMENT_IN_PROGRESS
    OrderRecord approvingOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.APPROVING,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(approvingOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of("APPROVE"));
    assertThatThrownBy(() -> orderPaymentService.getPaymentSession(7L, "901"))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(OrderErrorCode.PAYMENT_IN_PROGRESS);

    // Past expires_at -> 409 ORDER_EXPIRED
    OrderRecord expiredReadyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            NOW_UTC,
            null);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(expiredReadyOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    assertThatThrownBy(() -> orderPaymentService.getPaymentSession(7L, "901"))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(OrderErrorCode.ORDER_EXPIRED);

    // Foreign/missing order -> 404 RESOURCE_NOT_FOUND
    when(orderMapper.findByIdAndBuyerId(901L, 8L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> orderPaymentService.getPaymentSession(8L, "901"))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  @Test
  void commitsApprovingBeforeCallingTossOutsideLockAndFinalizesSoldOnApproval() {
    OrderRecord readyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            EXPIRES_UTC,
            null);
    OrderRecord approvingOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.APPROVING,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    OrderRecord paidOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            NOW_UTC);

    stubPhase1Start(readyOrder, 1601L);
    stubPhase2Locks(approvingOrder, 1601L);
    when(orderMapper.completeOrderApproval(901L, NOW_UTC, NOW_UTC)).thenReturn(1);
    when(orderMapper.moveSaleHeldToSold(801L, 2)).thenReturn(1);
    when(orderMapper.moveMemberHeldToPaid(801L, 7L, 2)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            eq(1601L), eq("SUCCEEDED"), isNull(), isNull(), eq(NOW_UTC), eq(NOW_UTC)))
        .thenReturn(1);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(paidOrder));
    when(orderMapper.findLatestPaymentOperation(901L))
        .thenReturn(
            Optional.of(
                new OrderPaymentOperationSummary(
                    1601L, "APPROVE", "BUYER", "SUCCEEDED", null, NOW_UTC, NOW_UTC, NOW_UTC)));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());

    when(tossPaymentClient.confirmPayment(any(TossConfirmCommand.class)))
        .thenAnswer(inv -> {
          assertThat(inTransaction.get())
              .as("Toss confirm must be called outside DB transaction/lock")
              .isFalse();
          executionLog.add("TOSS_CALL");
          return TossConfirmResult.approved(NOW_UTC);
        });

    OrderPaymentResult result =
        orderPaymentService.confirmPayment(
            7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L));

    assertThat(executionLog)
        .containsExactly("TX_BEGIN", "TX_COMMIT", "TOSS_CALL", "TX_BEGIN", "TX_COMMIT");
    assertThat(result.pending()).isFalse();
    assertThat(result.response().result()).isEqualTo("CONFIRMED");
    assertThat(result.response().nextCheckAfterSeconds()).isNull();
    assertThat(result.response().order().status()).isEqualTo("PAID");
    assertThat(result.response().order().paymentStatus()).isEqualTo("SUCCEEDED");
    assertThat(result.response().order().allocationState()).isEqualTo("SOLD");
    verify(orderMapper).moveSaleHeldToSold(801L, 2);
    verify(orderMapper).moveMemberHeldToPaid(801L, 7L, 2);
    verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
  }

  @Test
  void releasesHeldAllocationWhenTossExplicitlyRejectsApproval() {
    OrderRecord readyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            EXPIRES_UTC,
            null);
    OrderRecord approvingOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.APPROVING,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    OrderRecord failedOrder =
        sampleOrder(
            OrderStatus.FAILED,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.FAILED,
            OrderAllocationState.RELEASED,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);

    stubPhase1Start(readyOrder, 1602L);
    stubPhase2Locks(approvingOrder, 1602L);
    when(orderMapper.failOrderApproval(901L, NOW_UTC)).thenReturn(1);
    when(orderMapper.decrementSaleHeldQuantity(801L, 2)).thenReturn(1);
    when(orderMapper.decrementMemberHeldQuantity(801L, 7L, 2)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            eq(1602L), eq("FAILED"), eq("REJECT_CARD_COMPANY"), isNull(), eq(NOW_UTC), eq(NOW_UTC)))
        .thenReturn(1);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(failedOrder));
    when(orderMapper.findLatestPaymentOperation(901L))
        .thenReturn(
            Optional.of(
                new OrderPaymentOperationSummary(
                    1602L,
                    "APPROVE",
                    "BUYER",
                    "FAILED",
                    "REJECT_CARD_COMPANY",
                    NOW_UTC,
                    NOW_UTC,
                    NOW_UTC)));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(tossPaymentClient.confirmPayment(any()))
        .thenReturn(TossConfirmResult.rejected("REJECT_CARD_COMPANY"));

    OrderPaymentResult result =
        orderPaymentService.confirmPayment(
            7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L));

    assertThat(result.pending()).isFalse();
    assertThat(result.response().result()).isEqualTo("FAILED");
    assertThat(result.response().order().status()).isEqualTo("FAILED");
    assertThat(result.response().order().allocationState()).isEqualTo("RELEASED");
    verify(orderMapper).decrementSaleHeldQuantity(801L, 2);
    verify(orderMapper).decrementMemberHeldQuantity(801L, 7L, 2);
    verify(orderMapper, never()).moveSaleHeldToSold(anyLong(), anyInt());
  }

  @Test
  void preservesHeldAllocationAndReturns202PendingWhenTossOutcomeIsUnknown() {
    OrderRecord readyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            EXPIRES_UTC,
            null);
    OrderRecord approvingOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.APPROVING,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    OrderRecord unknownOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.APPROVAL_UNKNOWN,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);

    stubPhase1Start(readyOrder, 1603L);
    stubPhase2Locks(approvingOrder, 1603L);
    when(orderMapper.markOrderApprovalUnknown(901L, NOW_UTC)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            eq(1603L),
            eq("UNKNOWN"),
            eq("NETWORK_ERROR"),
            eq(NOW_UTC.plusSeconds(5)),
            isNull(),
            eq(NOW_UTC)))
        .thenReturn(1);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(unknownOrder));
    when(orderMapper.findLatestPaymentOperation(901L))
        .thenReturn(
            Optional.of(
                new OrderPaymentOperationSummary(
                    1603L,
                    "APPROVE",
                    "BUYER",
                    "UNKNOWN",
                    "NETWORK_ERROR",
                    null,
                    NOW_UTC,
                    NOW_UTC)));
    when(orderMapper.findActivePaymentOperationKinds(901L))
        .thenReturn(List.of())
        .thenReturn(List.of("APPROVE"));
    when(tossPaymentClient.confirmPayment(any()))
        .thenReturn(TossConfirmResult.unknown("NETWORK_ERROR"));

    OrderPaymentResult result =
        orderPaymentService.confirmPayment(
            7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L));

    assertThat(result.pending()).isTrue();
    assertThat(result.response().result()).isEqualTo("CHECK_REQUIRED");
    assertThat(result.response().nextCheckAfterSeconds()).isEqualTo(5);
    assertThat(result.response().order().status()).isEqualTo("PAYMENT_PENDING");
    assertThat(result.response().order().paymentStatus()).isEqualTo("APPROVAL_UNKNOWN");
    assertThat(result.response().order().allocationState()).isEqualTo("HELD");
    verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
    verify(orderMapper, never()).moveSaleHeldToSold(anyLong(), anyInt());
  }

  @Test
  void returnsCurrentResultOnSamePaymentKeyReplayAndRejectsDifferentKey() {
    OrderRecord paidOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            NOW_UTC);
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(paidOrder));
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());

    // Same key replay -> returns current CONFIRMED result without calling Toss
    OrderPaymentResult replay =
        orderPaymentService.confirmPayment(
            7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L));
    assertThat(replay.pending()).isFalse();
    assertThat(replay.response().result()).isEqualTo("CONFIRMED");
    verify(tossPaymentClient, never()).confirmPayment(any());

    // Different key -> 422 PAYMENT_KEY_MISMATCH
    assertThatThrownBy(() ->
            orderPaymentService.confirmPayment(
                7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, "different_key", 27_000L)))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(OrderErrorCode.PAYMENT_KEY_MISMATCH);
    verify(tossPaymentClient, never()).confirmPayment(any());
  }

  @Test
  void rejectsNoChargeAmountTamperingOrderNumberMismatchExpiryAndForeignPaymentKey() {
    // NO_CHARGE -> 409 STATE_CONFLICT
    OrderRecord noChargeOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.NO_CHARGE,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            0L,
            null,
            EXPIRES_UTC,
            CREATED_UTC);
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(noChargeOrder));
    assertThatThrownBy(() ->
            orderPaymentService.confirmPayment(
                7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 1_000L)))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.STATE_CONFLICT);

    // Amount mismatch -> 422 PAYMENT_AMOUNT_MISMATCH
    OrderRecord readyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            EXPIRES_UTC,
            null);
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(readyOrder));
    assertThatThrownBy(() ->
            orderPaymentService.confirmPayment(
                7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 100L)))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(OrderErrorCode.PAYMENT_AMOUNT_MISMATCH);

    // Order number mismatch -> 409 STATE_CONFLICT
    assertThatThrownBy(() ->
            orderPaymentService.confirmPayment(
                7L, "901", new ConfirmPaymentRequest("OTHER-ORDER", PAYMENT_KEY, 27_000L)))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.STATE_CONFLICT);

    // Expired order -> 409 ORDER_EXPIRED
    OrderRecord expiredReadyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            NOW_UTC,
            null);
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(expiredReadyOrder));
    assertThatThrownBy(() ->
            orderPaymentService.confirmPayment(
                7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L)))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(OrderErrorCode.ORDER_EXPIRED);

    // Payment key already bound to another order (uq_orders_3 DuplicateKeyException) -> 422
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(readyOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(orderMapper.startOrderApproval(901L, PAYMENT_KEY, NOW_UTC))
        .thenThrow(new DuplicateKeyException("uq_orders_3"));
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(readyOrder));
    assertThatThrownBy(() ->
            orderPaymentService.confirmPayment(
                7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L)))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(OrderErrorCode.PAYMENT_KEY_MISMATCH);

    verify(tossPaymentClient, never()).confirmPayment(any());
    assertThat(new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L).toString())
        .doesNotContain(PAYMENT_KEY);
  }

  @Test
  void handlePaymentInterruptionFailsOrExpiresReadyOrderOnlyWhenLookupIsNotApproved() {
    OrderRecord readyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            EXPIRES_UTC,
            null);
    OrderRecord failedOrder =
        sampleOrder(
            OrderStatus.FAILED,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.FAILED,
            OrderAllocationState.RELEASED,
            27_000L,
            null,
            EXPIRES_UTC,
            null);

    when(orderMapper.findByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(readyOrder))
        .thenReturn(Optional.of(failedOrder));
    when(orderMapper.findAnyPaymentOperationId(901L)).thenReturn(Optional.empty());
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 2, 0)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 2, 0)));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(readyOrder));
    when(orderMapper.failReadyOrderOnInterruption(901L, NOW_UTC)).thenReturn(1);
    when(orderMapper.decrementSaleHeldQuantity(801L, 2)).thenReturn(1);
    when(orderMapper.decrementMemberHeldQuantity(801L, 7L, 2)).thenReturn(1);
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.notApproved("NOT_FOUND_PAYMENT"));

    OrderPaymentResult failedResult =
        orderPaymentService.handlePaymentInterruption(
            7L, "901", new PaymentInterruptionRequest("PAY_PROCESS_CANCELED"));

    assertThat(failedResult.pending()).isFalse();
    assertThat(failedResult.response().order().status()).isEqualTo("FAILED");
    assertThat(failedResult.response().order().paymentStatus()).isEqualTo("FAILED");
    assertThat(failedResult.response().order().allocationState()).isEqualTo("RELEASED");
    verify(orderMapper, times(1)).failReadyOrderOnInterruption(901L, NOW_UTC);
    verify(orderMapper, never()).expireReadyOrderOnInterruption(anyLong(), any());
    verify(orderMapper, times(1)).decrementSaleHeldQuantity(801L, 2);
    verify(orderMapper, times(1)).decrementMemberHeldQuantity(801L, 7L, 2);

    // Expired READY order + NOT_APPROVED -> expireReadyOrderOnInterruption
    OrderRecord expiredReadyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            NOW_UTC,
            null);
    OrderRecord expiredOrder =
        sampleOrder(
            OrderStatus.EXPIRED,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.FAILED,
            OrderAllocationState.RELEASED,
            27_000L,
            null,
            NOW_UTC,
            null);
    when(orderMapper.findByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(expiredReadyOrder))
        .thenReturn(Optional.of(expiredOrder));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(expiredReadyOrder));
    when(orderMapper.expireReadyOrderOnInterruption(901L, NOW_UTC)).thenReturn(1);

    OrderPaymentResult expiredResult =
        orderPaymentService.handlePaymentInterruption(
            7L, "901", new PaymentInterruptionRequest("PAY_PROCESS_CANCELED"));

    assertThat(expiredResult.pending()).isFalse();
    assertThat(expiredResult.response().order().status()).isEqualTo("EXPIRED");
    verify(orderMapper, times(1)).expireReadyOrderOnInterruption(901L, NOW_UTC);
    verify(orderMapper, times(2)).decrementSaleHeldQuantity(801L, 2);
    verify(orderMapper, times(2)).decrementMemberHeldQuantity(801L, 7L, 2);
  }

  @Test
  void handlePaymentInterruptionKeepsHeldOnUnknownOrStartedApprovalAndValidatesProviderCode() {
    OrderRecord readyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            EXPIRES_UTC,
            null);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(readyOrder));
    when(orderMapper.findAnyPaymentOperationId(901L)).thenReturn(Optional.empty());
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.unknown("HTTP_500"));

    OrderPaymentResult unknownResult =
        orderPaymentService.handlePaymentInterruption(
            7L, "901", new PaymentInterruptionRequest("USER_CANCEL"));

    assertThat(unknownResult.pending()).isTrue();
    assertThat(unknownResult.response().result()).isEqualTo("CHECK_REQUIRED");
    assertThat(unknownResult.response().nextCheckAfterSeconds()).isEqualTo(5);
    verify(orderMapper, never()).failReadyOrderOnInterruption(anyLong(), any());
    verify(orderMapper, never()).expireReadyOrderOnInterruption(anyLong(), any());
    verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());

    // APPROVAL_UNKNOWN or existing operation -> never calls lookupPayment or releases inventory
    OrderRecord approvalUnknownOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.APPROVAL_UNKNOWN,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(approvalUnknownOrder));
    when(orderMapper.findAnyPaymentOperationId(901L)).thenReturn(Optional.of(41L));

    OrderPaymentResult deferredResult =
        orderPaymentService.handlePaymentInterruption(7L, "901", null);

    assertThat(deferredResult.pending()).isTrue();
    assertThat(deferredResult.response().result()).isEqualTo("CHECK_REQUIRED");
    verify(tossPaymentClient, times(1)).lookupPayment(any());
    verify(orderMapper, never()).failReadyOrderOnInterruption(anyLong(), any());
    verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());

    // providerCode > 100 chars -> 400 INVALID_INPUT
    assertThatThrownBy(() ->
            orderPaymentService.handlePaymentInterruption(
                7L, "901", new PaymentInterruptionRequest("A".repeat(101))))
        .isInstanceOf(ApiException.class)
        .extracting("errorCode")
        .isEqualTo(CommonErrorCode.INVALID_INPUT);
  }

  @Test
  void recheckPaymentResultReconcilesApprovalUnknownWithoutInsertingApproveAndSkipsReadyOrPaid() {
    OrderRecord approvalUnknownOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.APPROVAL_UNKNOWN,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    OrderRecord paidOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            NOW_UTC.minusSeconds(2));
    PaymentOperationRecord unknownOp =
        new PaymentOperationRecord(
            77L,
            901L,
            "APPROVE",
            "BUYER",
            "11111111-2222-3333-4444-555555555555",
            "approve-901-key",
            "UNKNOWN",
            2,
            NOW_UTC.minusSeconds(1),
            null,
            "HTTP_500",
            null,
            CREATED_UTC,
            NOW_UTC.minusSeconds(10));

    // 1) Lookup remains UNKNOWN -> returns CHECK_REQUIRED with backoff delay (attempt=2 -> 10s)
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(approvalUnknownOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of("APPROVE"));
    when(orderMapper.findLatestActivePaymentOperation(901L)).thenReturn(Optional.of(unknownOp));
    when(orderMapper.lockPaymentOperationById(77L)).thenReturn(Optional.of(unknownOp));
    when(orderMapper.claimPaymentOperationLease(77L, NOW_UTC.plusSeconds(30), NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findById(901L)).thenReturn(Optional.of(approvalUnknownOrder));
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 2, 0)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 2, 0)));
    when(orderMapper.lockOrderById(901L)).thenReturn(Optional.of(approvalUnknownOrder));
    when(orderMapper.markOrderApprovalUnknown(901L, NOW_UTC)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            77L, "UNKNOWN", "HTTP_500", NOW_UTC.plusSeconds(10), null, NOW_UTC))
        .thenReturn(1);
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.unknown("HTTP_500"));

    OrderPaymentResult stillUnknown = orderPaymentService.recheckPaymentResult(7L, "901");

    assertThat(stillUnknown.pending()).isTrue();
    assertThat(stillUnknown.response().result()).isEqualTo("CHECK_REQUIRED");
    assertThat(stillUnknown.response().nextCheckAfterSeconds()).isEqualTo(10);
    verify(orderMapper, never()).insertPaymentOperation(any());

    // 2) Subsequent lookup returns APPROVED -> converges to PAID/CONFIRMED
    when(orderMapper.findById(901L))
        .thenReturn(Optional.of(approvalUnknownOrder))
        .thenReturn(Optional.of(paidOrder));
    when(orderMapper.completeOrderApproval(901L, NOW_UTC.minusSeconds(2), NOW_UTC)).thenReturn(1);
    when(orderMapper.moveSaleHeldToSold(801L, 2)).thenReturn(1);
    when(orderMapper.moveMemberHeldToPaid(801L, 7L, 2)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(77L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(PAYMENT_KEY, NOW_UTC.minusSeconds(2)));

    OrderPaymentResult converged = orderPaymentService.recheckPaymentResult(7L, "901");

    assertThat(converged.pending()).isFalse();
    assertThat(converged.response().order().status()).isEqualTo("PAID");
    assertThat(converged.response().result()).isEqualTo("CONFIRMED");
    verify(orderMapper, never()).insertPaymentOperation(any());

    // 3) READY (no active operation) and already PAID -> returns current state without lookup
    OrderRecord readyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            EXPIRES_UTC,
            null);
    when(orderMapper.findByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(readyOrder))
        .thenReturn(Optional.of(paidOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());

    OrderPaymentResult readyResult = orderPaymentService.recheckPaymentResult(7L, "901");
    OrderPaymentResult paidResult = orderPaymentService.recheckPaymentResult(7L, "901");

    assertThat(readyResult.pending()).isFalse();
    assertThat(paidResult.pending()).isFalse();
    verify(tossPaymentClient, times(2)).lookupPayment(any());
  }

  @Test
  void cancelsPaidTossOrderFullAmountIncludingDeliveryFeeAndRestoresAllocationOnce() {
    OrderRecord paidOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC.plusMinutes(1));
    OrderRecord cancellingOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLING,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC.plusMinutes(1),
            "BUYER");
    OrderRecord cancelledOrder =
        sampleOrder(
            OrderStatus.CANCELLED,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLED,
            OrderAllocationState.RELEASED,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC.plusMinutes(1),
            "BUYER");

    when(orderMapper.findByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(paidOrder))
        .thenReturn(Optional.of(cancelledOrder));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(paidOrder))
        .thenReturn(Optional.of(cancellingOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(orderMapper.startOrderBuyerCancellation(901L, NOW_UTC)).thenReturn(1);
    doAnswer(
            inv -> {
              NewPaymentOperation op = inv.getArgument(0);
              op.setId(2601L);
              assertThat(op.getKind()).isEqualTo("CANCEL");
              assertThat(op.getOrigin()).isEqualTo("BUYER");
              assertThat(op.getStatus()).isEqualTo("IN_FLIGHT");
              return 1;
            })
        .when(orderMapper)
        .insertPaymentOperation(any(NewPaymentOperation.class));

    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 0, 2)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 0, 2)));
    when(orderMapper.lockPaymentOperationById(2601L))
        .thenReturn(
            Optional.of(
                new PaymentOperationRecord(
                    2601L,
                    901L,
                    "CANCEL",
                    "BUYER",
                    "11111111-2222-3333-4444-555555555555",
                    "cancel-buyer-901-key",
                    "IN_FLIGHT",
                    1,
                    NOW_UTC.plusSeconds(5),
                    null,
                    null,
                    null,
                    NOW_UTC,
                    NOW_UTC)));
    when(orderMapper.completeOrderCancellation(
            901L, PAYMENT_KEY, CREATED_UTC.plusMinutes(1), NOW_UTC, "BUYER", NOW_UTC))
        .thenReturn(1);
    when(orderMapper.decrementSaleSoldQuantity(801L, 2)).thenReturn(1);
    when(orderMapper.decrementMemberPaidQuantity(801L, 7L, 2)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            2601L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findLatestPaymentOperation(901L))
        .thenReturn(
            Optional.of(
                new OrderPaymentOperationSummary(
                    2601L, "CANCEL", "BUYER", "SUCCEEDED", null, NOW_UTC, NOW_UTC, NOW_UTC)));

    when(tossPaymentClient.cancelPayment(any(TossCancelCommand.class)))
        .thenAnswer(inv -> {
          assertThat(inTransaction.get())
              .as("Toss cancel must be called outside DB transaction/lock")
              .isFalse();
          executionLog.add("TOSS_CALL");
          return TossCancelResult.cancelled(NOW_UTC);
        });

    OrderPaymentResult result = orderPaymentService.cancelOrder(7L, "901");

    assertThat(executionLog)
        .containsExactly("TX_BEGIN", "TX_COMMIT", "TOSS_CALL", "TX_BEGIN", "TX_COMMIT");
    assertThat(result.pending()).isFalse();
    assertThat(result.response().result()).isEqualTo("CANCELLED");
    assertThat(result.response().nextCheckAfterSeconds()).isNull();
    assertThat(result.response().order().status()).isEqualTo("CANCELLED");
    assertThat(result.response().order().paymentStatus()).isEqualTo("CANCELLED");
    assertThat(result.response().order().allocationState()).isEqualTo("RELEASED");

    ArgumentCaptor<TossCancelCommand> cmdCaptor = ArgumentCaptor.forClass(TossCancelCommand.class);
    verify(tossPaymentClient).cancelPayment(cmdCaptor.capture());
    assertThat(cmdCaptor.getValue().paymentKey()).isEqualTo(PAYMENT_KEY);
    assertThat(cmdCaptor.getValue().orderNumber()).isEqualTo(ORDER_NUMBER);
    assertThat(cmdCaptor.getValue().cancelAmount()).isEqualTo(27_000L);
    assertThat(cmdCaptor.getValue().cancelReason()).isEqualTo("구매자 전체 취소");

    verify(orderMapper).startOrderBuyerCancellation(901L, NOW_UTC);
    verify(orderMapper).insertPaymentOperation(any(NewPaymentOperation.class));
    verify(orderMapper)
        .completeOrderCancellation(
            901L, PAYMENT_KEY, CREATED_UTC.plusMinutes(1), NOW_UTC, "BUYER", NOW_UTC);
    verify(orderMapper).decrementSaleSoldQuantity(801L, 2);
    verify(orderMapper).decrementMemberPaidQuantity(801L, 7L, 2);
    verify(orderMapper)
        .updatePaymentOperationOutcome(2601L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC);
  }

  @Test
  void cancelsZeroChargeOrderInternallyWithoutExternalCallAndRestoresAllocationOnce() {
    OrderRecord noChargeOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.NO_CHARGE,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            0L,
            null,
            EXPIRES_UTC,
            CREATED_UTC);
    OrderRecord cancelledOrder =
        sampleOrder(
            OrderStatus.CANCELLED,
            PaymentProvider.NO_CHARGE,
            PaymentStatus.CANCELLED,
            OrderAllocationState.RELEASED,
            0L,
            null,
            EXPIRES_UTC,
            CREATED_UTC,
            "BUYER");

    when(orderMapper.findByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(noChargeOrder))
        .thenReturn(Optional.of(cancelledOrder));
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(new OrderSaleLockTarget(801L, 20L, 100L, 10L, 0L, 0L, "출고 안내", 0, 2)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 0, 2)));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(noChargeOrder));
    when(orderMapper.completeOrderCancellation(901L, null, CREATED_UTC, NOW_UTC, "BUYER", NOW_UTC))
        .thenReturn(1);
    when(orderMapper.decrementSaleSoldQuantity(801L, 2)).thenReturn(1);
    when(orderMapper.decrementMemberPaidQuantity(801L, 7L, 2)).thenReturn(1);
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());

    OrderPaymentResult result = orderPaymentService.cancelOrder(7L, "901");

    assertThat(result.pending()).isFalse();
    assertThat(result.response().result()).isEqualTo("CANCELLED");
    assertThat(result.response().order().status()).isEqualTo("CANCELLED");
    assertThat(result.response().order().allocationState()).isEqualTo("RELEASED");
    verify(tossPaymentClient, never()).cancelPayment(any());
    verify(orderMapper, never()).insertPaymentOperation(any());
    verify(orderMapper)
        .completeOrderCancellation(901L, null, CREATED_UTC, NOW_UTC, "BUYER", NOW_UTC);
    verify(orderMapper).decrementSaleSoldQuantity(801L, 2);
    verify(orderMapper).decrementMemberPaidQuantity(801L, 7L, 2);
  }

  @Test
  void returns200CancelledWithoutExternalCallOrRestoreWhenAlreadyCancelled() {
    OrderRecord cancelledOrder =
        sampleOrder(
            OrderStatus.CANCELLED,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLED,
            OrderAllocationState.RELEASED,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC,
            "BUYER");

    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(cancelledOrder));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(cancelledOrder));
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());

    OrderPaymentResult result = orderPaymentService.cancelOrder(7L, "901");

    assertThat(result.pending()).isFalse();
    assertThat(result.response().result()).isEqualTo("CANCELLED");
    verify(tossPaymentClient, never()).cancelPayment(any());
    verify(orderMapper, never()).insertPaymentOperation(any());
    verify(orderMapper, never()).decrementSaleSoldQuantity(anyLong(), anyInt());
    verify(orderMapper, never()).decrementMemberPaidQuantity(anyLong(), anyLong(), anyInt());
  }

  @Test
  void returns202CheckRequiredWithoutNewOperationWhenCancellingOrActiveCancelExists() {
    // 1) CANCELLING / CANCEL_UNKNOWN with BUYER active CANCEL operation
    OrderRecord cancellingOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLING,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC,
            "BUYER");
    PaymentOperationRecord buyerCancelOp =
        new PaymentOperationRecord(
            2601L,
            901L,
            "CANCEL",
            "BUYER",
            "req-1",
            "cancel-buyer-901",
            "IN_FLIGHT",
            1,
            NOW_UTC.plusSeconds(5),
            null,
            null,
            null,
            NOW_UTC,
            NOW_UTC);

    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(cancellingOrder));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(cancellingOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of("CANCEL"));
    when(orderMapper.findLatestActivePaymentOperation(901L)).thenReturn(Optional.of(buyerCancelOp));
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());

    OrderPaymentResult buyerInFlight = orderPaymentService.cancelOrder(7L, "901");

    assertThat(buyerInFlight.pending()).isTrue();
    assertThat(buyerInFlight.response().result()).isEqualTo("CHECK_REQUIRED");
    assertThat(buyerInFlight.response().nextCheckAfterSeconds()).isEqualTo(5);

    // 2) PAID/SUCCEEDED with active SYSTEM_LATE_APPROVAL CANCEL operation
    OrderRecord lateCancelOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCEL_UNKNOWN,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC,
            "SYSTEM_LATE_APPROVAL");
    PaymentOperationRecord systemCancelOp =
        new PaymentOperationRecord(
            2602L,
            901L,
            "CANCEL",
            "SYSTEM_LATE_APPROVAL",
            "req-2",
            "cancel-sys-901",
            "UNKNOWN",
            1,
            NOW_UTC.plusSeconds(5),
            null,
            "HTTP_500",
            null,
            NOW_UTC,
            NOW_UTC);

    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(lateCancelOrder));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(lateCancelOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of("CANCEL"));
    when(orderMapper.findLatestActivePaymentOperation(901L))
        .thenReturn(Optional.of(systemCancelOp));

    OrderPaymentResult systemPending = orderPaymentService.cancelOrder(7L, "901");

    assertThat(systemPending.pending()).isTrue();
    assertThat(systemPending.response().result()).isEqualTo("CHECK_REQUIRED");
    assertThat(systemPending.response().nextCheckAfterSeconds()).isEqualTo(5);
    verify(tossPaymentClient, never()).cancelPayment(any());
    verify(orderMapper, never()).insertPaymentOperation(any());
  }

  @Test
  void restoresPaidStateAndClearsCancelOriginWhenTossRejectsCancellation() {
    OrderRecord paidOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC);
    OrderRecord cancellingOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLING,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC,
            "BUYER");

    when(orderMapper.findByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(paidOrder))
        .thenReturn(Optional.of(paidOrder));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(paidOrder))
        .thenReturn(Optional.of(cancellingOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(orderMapper.startOrderBuyerCancellation(901L, NOW_UTC)).thenReturn(1);
    doAnswer(
            inv -> {
              NewPaymentOperation op = inv.getArgument(0);
              op.setId(2603L);
              return 1;
            })
        .when(orderMapper)
        .insertPaymentOperation(any(NewPaymentOperation.class));

    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 0, 2)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 0, 2)));
    when(orderMapper.lockPaymentOperationById(2603L))
        .thenReturn(
            Optional.of(
                new PaymentOperationRecord(
                    2603L,
                    901L,
                    "CANCEL",
                    "BUYER",
                    "req-3",
                    "cancel-buyer-901",
                    "IN_FLIGHT",
                    1,
                    NOW_UTC.plusSeconds(5),
                    null,
                    null,
                    null,
                    NOW_UTC,
                    NOW_UTC)));
    when(orderMapper.restoreOrderAfterCancelRejected(901L, true, NOW_UTC)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            2603L, "FAILED", "NOT_CANCELABLE_PAYMENT", null, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());

    when(tossPaymentClient.cancelPayment(any()))
        .thenReturn(TossCancelResult.rejected("NOT_CANCELABLE_PAYMENT"));

    OrderPaymentResult result = orderPaymentService.cancelOrder(7L, "901");

    assertThat(result.pending()).isFalse();
    assertThat(result.response().result()).isEqualTo("CONFIRMED");
    assertThat(result.response().order().status()).isEqualTo("PAID");
    verify(orderMapper).restoreOrderAfterCancelRejected(901L, true, NOW_UTC);
    verify(orderMapper)
        .updatePaymentOperationOutcome(
            2603L, "FAILED", "NOT_CANCELABLE_PAYMENT", null, NOW_UTC, NOW_UTC);
    verify(orderMapper, never()).decrementSaleSoldQuantity(anyLong(), anyInt());
    verify(orderMapper, never()).decrementMemberPaidQuantity(anyLong(), anyLong(), anyInt());
  }

  @Test
  void marksCancelUnknownAndKeepsAllocationWhenCancelResultIsUnknownOrThrowsRuntimeException() {
    OrderRecord paidOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC);
    OrderRecord cancellingOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLING,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC,
            "BUYER");
    OrderRecord cancelUnknownOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCEL_UNKNOWN,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC,
            "BUYER");

    when(orderMapper.findByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(paidOrder))
        .thenReturn(Optional.of(cancelUnknownOrder))
        .thenReturn(Optional.of(paidOrder))
        .thenReturn(Optional.of(cancelUnknownOrder));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(paidOrder))
        .thenReturn(Optional.of(cancellingOrder))
        .thenReturn(Optional.of(paidOrder))
        .thenReturn(Optional.of(cancellingOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L))
        .thenReturn(List.of())
        .thenReturn(List.of("CANCEL"))
        .thenReturn(List.of())
        .thenReturn(List.of("CANCEL"));
    when(orderMapper.startOrderBuyerCancellation(901L, NOW_UTC)).thenReturn(1);
    doAnswer(
            inv -> {
              NewPaymentOperation op = inv.getArgument(0);
              op.setId(2604L);
              return 1;
            })
        .when(orderMapper)
        .insertPaymentOperation(any(NewPaymentOperation.class));
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 0, 2)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 0, 2)));
    when(orderMapper.lockPaymentOperationById(2604L))
        .thenReturn(
            Optional.of(
                new PaymentOperationRecord(
                    2604L,
                    901L,
                    "CANCEL",
                    "BUYER",
                    "req-4",
                    "cancel-buyer-901",
                    "IN_FLIGHT",
                    1,
                    NOW_UTC.plusSeconds(5),
                    null,
                    null,
                    null,
                    NOW_UTC,
                    NOW_UTC)));
    when(orderMapper.markOrderCancelUnknown(901L, NOW_UTC)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            eq(2604L), eq("UNKNOWN"), any(), eq(NOW_UTC.plusSeconds(5)), isNull(), eq(NOW_UTC)))
        .thenReturn(1);
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());

    // 1) Explicit UNKNOWN
    when(tossPaymentClient.cancelPayment(any())).thenReturn(TossCancelResult.unknown("HTTP_500"));
    OrderPaymentResult unknownResult = orderPaymentService.cancelOrder(7L, "901");
    assertThat(unknownResult.pending()).isTrue();
    assertThat(unknownResult.response().result()).isEqualTo("CHECK_REQUIRED");
    assertThat(unknownResult.response().nextCheckAfterSeconds()).isEqualTo(5);

    // 2) RuntimeException
    when(tossPaymentClient.cancelPayment(any())).thenThrow(new IllegalStateException("timeout"));
    OrderPaymentResult exceptionResult = orderPaymentService.cancelOrder(7L, "901");
    assertThat(exceptionResult.pending()).isTrue();
    assertThat(exceptionResult.response().result()).isEqualTo("CHECK_REQUIRED");
    assertThat(exceptionResult.response().nextCheckAfterSeconds()).isEqualTo(5);

    verify(orderMapper, times(2)).markOrderCancelUnknown(901L, NOW_UTC);
    verify(orderMapper)
        .updatePaymentOperationOutcome(
            2604L, "UNKNOWN", "HTTP_500", NOW_UTC.plusSeconds(5), null, NOW_UTC);
    verify(orderMapper)
        .updatePaymentOperationOutcome(
            2604L, "UNKNOWN", "CLIENT_RUNTIME_ERROR", NOW_UTC.plusSeconds(5), null, NOW_UTC);
    verify(orderMapper, never()).decrementSaleSoldQuantity(anyLong(), anyInt());
    verify(orderMapper, never()).decrementMemberPaidQuantity(anyLong(), anyLong(), anyInt());
  }

  @Test
  void rejectsCancellationForNonPaidStatusesWith409OrderNotCancellable() {
    for (OrderStatus nonCancellableStatus :
        List.of(OrderStatus.PAYMENT_PENDING, OrderStatus.FAILED, OrderStatus.EXPIRED)) {
      OrderRecord order =
          sampleOrder(
              nonCancellableStatus,
              PaymentProvider.TOSS_TEST,
              PaymentStatus.READY,
              OrderAllocationState.HELD,
              27_000L,
              null,
              EXPIRES_UTC,
              null);
      when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(order));
      when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(order));
      when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());

      assertThatThrownBy(() -> orderPaymentService.cancelOrder(7L, "901"))
          .isInstanceOf(ApiException.class)
          .extracting("errorCode")
          .isEqualTo(OrderErrorCode.ORDER_NOT_CANCELLABLE);
    }
    verify(tossPaymentClient, never()).cancelPayment(any());
  }

  @Test
  void keepsCancelledStateWithoutExternalCallWhenConfirmPaymentReplaysOnCancelledOrder() {
    OrderRecord cancelledOrder =
        sampleOrder(
            OrderStatus.CANCELLED,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLED,
            OrderAllocationState.RELEASED,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC,
            "BUYER");
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(cancelledOrder));
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());

    OrderPaymentResult result =
        orderPaymentService.confirmPayment(
            7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L));

    assertThat(result.pending()).isFalse();
    assertThat(result.response().result()).isEqualTo("CANCELLED");
    assertThat(result.response().order().status()).isEqualTo("CANCELLED");
    assertThat(result.response().order().allocationState()).isEqualTo("RELEASED");
    verify(tossPaymentClient, never()).confirmPayment(any());
    verify(orderMapper, never()).completeOrderApproval(anyLong(), any(), any());
  }

  @Test
  void confirmsNormallyWhenActualApprovalWasBeforeExpiresAtDespiteDelayedResponse() {
    LocalDateTime startUtc = EXPIRES_UTC.minusSeconds(1);
    LocalDateTime responseUtc = EXPIRES_UTC.plusSeconds(10);
    LocalDateTime approvedAtUtc = EXPIRES_UTC.minusSeconds(1);
    java.util.concurrent.atomic.AtomicReference<Instant> currentInstant =
        new java.util.concurrent.atomic.AtomicReference<>(startUtc.toInstant(ZoneOffset.UTC));
    Clock advancingClock =
        new Clock() {
          @Override
          public ZoneOffset getZone() {
            return ZoneOffset.UTC;
          }

          @Override
          public Clock withZone(java.time.ZoneId zone) {
            return this;
          }

          @Override
          public Instant instant() {
            return currentInstant.get();
          }
        };
    PiiViewMapper piiViewMapper = new PiiViewMapper(piiCipher);
    OrderProductSnapshotBuilder snapshotBuilder =
        new OrderProductSnapshotBuilder(JsonMapper.builder().build(), piiViewMapper);
    TransactionOperations noTx = TransactionOperations.withoutTransaction();
    OrderService localOrderService =
        new OrderService(
            orderMapper,
            categoryPolicyMapper,
            snapshotBuilder,
            piiCipher,
            piiViewMapper,
            noTx,
            advancingClock);
    OrderPaymentService delayedResponsePaymentService =
        new OrderPaymentService(
            orderMapper,
            localOrderService,
            snapshotBuilder,
            tossPaymentClient,
            noTx,
            advancingClock);

    OrderRecord readyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            EXPIRES_UTC,
            null);
    OrderRecord approvingOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.APPROVING,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    OrderRecord paidOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            approvedAtUtc);

    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(readyOrder))
        .thenReturn(Optional.of(approvingOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(orderMapper.startOrderApproval(901L, PAYMENT_KEY, startUtc)).thenReturn(1);
    doAnswer(
            inv -> {
              NewPaymentOperation op = inv.getArgument(0);
              op.setId(1691L);
              return 1;
            })
        .when(orderMapper)
        .insertPaymentOperation(any(NewPaymentOperation.class));
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 2, 0)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 2, 0)));
    when(orderMapper.lockPaymentOperationById(1691L))
        .thenReturn(
            Optional.of(
                new PaymentOperationRecord(
                    1691L,
                    901L,
                    "APPROVE",
                    "BUYER",
                    "req-delay",
                    "approve-901-delay",
                    "IN_FLIGHT",
                    1,
                    startUtc.plusSeconds(5),
                    null,
                    null,
                    null,
                    startUtc,
                    startUtc)));
    when(orderMapper.completeOrderApproval(901L, approvedAtUtc, responseUtc)).thenReturn(1);
    when(orderMapper.moveSaleHeldToSold(801L, 2)).thenReturn(1);
    when(orderMapper.moveMemberHeldToPaid(801L, 7L, 2)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            1691L, "SUCCEEDED", null, null, responseUtc, responseUtc))
        .thenReturn(1);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(paidOrder));
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
    when(tossPaymentClient.confirmPayment(any()))
        .thenAnswer(inv -> {
          currentInstant.set(responseUtc.toInstant(ZoneOffset.UTC));
          return TossConfirmResult.approved(approvedAtUtc);
        });

    OrderPaymentResult result =
        delayedResponsePaymentService.confirmPayment(
            7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L));

    assertThat(result.pending()).isFalse();
    assertThat(result.response().result()).isEqualTo("CONFIRMED");
    assertThat(result.response().order().status()).isEqualTo("PAID");
    assertThat(result.response().order().allocationState()).isEqualTo("SOLD");
    verify(orderMapper).completeOrderApproval(901L, approvedAtUtc, responseUtc);
    verify(orderMapper).moveSaleHeldToSold(801L, 2);
    verify(orderMapper).moveMemberHeldToPaid(801L, 7L, 2);
    verify(orderMapper, never()).markOrderLateApprovalCancelling(anyLong(), any(), any(), any());
  }

  @Test
  void marksLateApprovalCancellingAndEnqueuesCancelWhenApprovedAtOrAfterExpiresAt() {
    OrderRecord readyOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            27_000L,
            null,
            EXPIRES_UTC,
            null);
    OrderRecord approvingOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.APPROVING,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    OrderRecord cancellingOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLING,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            EXPIRES_UTC,
            "SYSTEM_LATE_APPROVAL");

    stubPhase1Start(readyOrder, 1692L);
    stubPhase2Locks(approvingOrder, 1692L);
    when(orderMapper.markOrderLateApprovalCancelling(901L, PAYMENT_KEY, EXPIRES_UTC, NOW_UTC))
        .thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            1692L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(cancellingOrder));
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
    when(tossPaymentClient.confirmPayment(any()))
        .thenReturn(TossConfirmResult.approved(EXPIRES_UTC));

    OrderPaymentResult result =
        orderPaymentService.confirmPayment(
            7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L));

    assertThat(result.pending()).isTrue();
    assertThat(result.response().result()).isEqualTo("CHECK_REQUIRED");
    verify(orderMapper).markOrderLateApprovalCancelling(901L, PAYMENT_KEY, EXPIRES_UTC, NOW_UTC);
    verify(orderMapper)
        .insertPaymentOperation(
            org.mockito.ArgumentMatchers.argThat((NewPaymentOperation op) ->
                op.getOrderId() == 901L
                    && "CANCEL".equals(op.getKind())
                    && "SYSTEM_LATE_APPROVAL".equals(op.getOrigin())
                    && "PENDING".equals(op.getStatus())));
    verify(orderMapper, never()).completeOrderApproval(anyLong(), any(), any());
    verify(orderMapper, never()).moveSaleHeldToSold(anyLong(), anyInt());
    verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
  }

  @Test
  void marksApprovalUnknownWithUntrustedApprovalTimeWhenApprovedAtIsNull() {
    for (LocalDateTime untrustedApprovedAt : new LocalDateTime[] {null}) {
      org.mockito.Mockito.reset(orderMapper, tossPaymentClient);
      OrderRecord readyOrder =
          sampleOrder(
              OrderStatus.PAYMENT_PENDING,
              PaymentProvider.TOSS_TEST,
              PaymentStatus.READY,
              OrderAllocationState.HELD,
              27_000L,
              null,
              EXPIRES_UTC,
              null);
      OrderRecord approvingOrder =
          sampleOrder(
              OrderStatus.PAYMENT_PENDING,
              PaymentProvider.TOSS_TEST,
              PaymentStatus.APPROVING,
              OrderAllocationState.HELD,
              27_000L,
              PAYMENT_KEY,
              EXPIRES_UTC,
              null);
      OrderRecord unknownOrder =
          sampleOrder(
              OrderStatus.PAYMENT_PENDING,
              PaymentProvider.TOSS_TEST,
              PaymentStatus.APPROVAL_UNKNOWN,
              OrderAllocationState.HELD,
              27_000L,
              PAYMENT_KEY,
              EXPIRES_UTC,
              null);

      stubPhase1Start(readyOrder, 1693L);
      stubPhase2Locks(approvingOrder, 1693L);
      when(orderMapper.markOrderApprovalUnknown(901L, NOW_UTC)).thenReturn(1);
      when(orderMapper.updatePaymentOperationOutcome(
              1693L, "UNKNOWN", "UNTRUSTED_APPROVAL_TIME", NOW_UTC.plusSeconds(5), null, NOW_UTC))
          .thenReturn(1);
      when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(unknownOrder));
      when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
      when(tossPaymentClient.confirmPayment(any()))
          .thenReturn(TossConfirmResult.approved(untrustedApprovedAt));

      OrderPaymentResult result =
          orderPaymentService.confirmPayment(
              7L, "901", new ConfirmPaymentRequest(ORDER_NUMBER, PAYMENT_KEY, 27_000L));

      assertThat(result.pending()).isTrue();
      assertThat(result.response().result()).isEqualTo("CHECK_REQUIRED");
      verify(orderMapper).markOrderApprovalUnknown(901L, NOW_UTC);
      verify(orderMapper)
          .updatePaymentOperationOutcome(
              1693L, "UNKNOWN", "UNTRUSTED_APPROVAL_TIME", NOW_UTC.plusSeconds(5), null, NOW_UTC);
      verify(orderMapper, never()).completeOrderApproval(anyLong(), any(), any());
      verify(orderMapper, never()).markOrderLateApprovalCancelling(anyLong(), any(), any(), any());
    }
  }

  @Test
  void rechecksExpiredReleasedOrderWithoutActiveOperationAcrossApprovedNotApprovedAndCancelled() {
    OrderRecord expiredOrder =
        sampleOrder(
            OrderStatus.EXPIRED,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.FAILED,
            OrderAllocationState.RELEASED,
            27_000L,
            null,
            EXPIRES_UTC,
            null);

    // 1) External APPROVED -> markOrderLateApprovalCancelling + CANCEL(SYSTEM_LATE_APPROVAL,
    // PENDING)
    OrderRecord cancellingOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLING,
            OrderAllocationState.RELEASED,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            NOW_UTC,
            "SYSTEM_LATE_APPROVAL");
    when(orderMapper.findByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(expiredOrder))
        .thenReturn(Optional.of(cancellingOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 0, 0)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 0, 0)));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(expiredOrder));
    when(orderMapper.markOrderLateApprovalCancelling(901L, PAYMENT_KEY, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(PAYMENT_KEY, NOW_UTC));

    OrderPaymentResult approvedResult = orderPaymentService.recheckPaymentResult(7L, "901");

    assertThat(approvedResult.pending()).isTrue();
    assertThat(approvedResult.response().result()).isEqualTo("CHECK_REQUIRED");
    verify(orderMapper).markOrderLateApprovalCancelling(901L, PAYMENT_KEY, NOW_UTC, NOW_UTC);
    verify(orderMapper)
        .insertPaymentOperation(
            org.mockito.ArgumentMatchers.argThat((NewPaymentOperation op) ->
                op.getOrderId() == 901L
                    && "CANCEL".equals(op.getKind())
                    && "SYSTEM_LATE_APPROVAL".equals(op.getOrigin())
                    && "PENDING".equals(op.getStatus())));

    // 2) External NOT_APPROVED -> returns EXPIRED without DB mutation
    org.mockito.Mockito.reset(orderMapper, tossPaymentClient);
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(expiredOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.notApproved("NOT_FOUND_PAYMENT"));

    OrderPaymentResult notApprovedResult = orderPaymentService.recheckPaymentResult(7L, "901");

    assertThat(notApprovedResult.pending()).isFalse();
    assertThat(notApprovedResult.response().result()).isEqualTo("EXPIRED");
    verify(orderMapper, never()).markOrderLateApprovalCancelling(anyLong(), any(), any(), any());
    verify(orderMapper, never())
        .completeOrderCancellation(anyLong(), any(), any(), any(), any(), any());
    verify(orderMapper, never()).insertPaymentOperation(any());

    // 3) External CANCELLED -> completeOrderCancellation(..., SYSTEM_LATE_APPROVAL, ...), no
    // release
    org.mockito.Mockito.reset(orderMapper, tossPaymentClient);
    OrderRecord cancelledOrder =
        sampleOrder(
            OrderStatus.CANCELLED,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLED,
            OrderAllocationState.RELEASED,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC,
            "SYSTEM_LATE_APPROVAL");
    when(orderMapper.findByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(expiredOrder))
        .thenReturn(Optional.of(cancelledOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 0, 0)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 0, 0)));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(expiredOrder));
    when(orderMapper.completeOrderCancellation(
            901L, PAYMENT_KEY, CREATED_UTC, NOW_UTC, "SYSTEM_LATE_APPROVAL", NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.cancelled(PAYMENT_KEY, CREATED_UTC, NOW_UTC));

    OrderPaymentResult cancelledResult = orderPaymentService.recheckPaymentResult(7L, "901");

    assertThat(cancelledResult.pending()).isFalse();
    assertThat(cancelledResult.response().result()).isEqualTo("CANCELLED");
    verify(orderMapper)
        .completeOrderCancellation(
            901L, PAYMENT_KEY, CREATED_UTC, NOW_UTC, "SYSTEM_LATE_APPROVAL", NOW_UTC);
    verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
    verify(orderMapper, never()).decrementSaleSoldQuantity(anyLong(), anyInt());
    verify(orderMapper, never()).decrementMemberHeldQuantity(anyLong(), anyLong(), anyInt());
    verify(orderMapper, never()).decrementMemberPaidQuantity(anyLong(), anyLong(), anyInt());
  }

  @Test
  void
      allowsBuyerExplicitRetryCancelAfterLateApprovalRejectionAndPreservesLateOriginOnReRejection() {
    for (OrderAllocationState state :
        new OrderAllocationState[] {OrderAllocationState.HELD, OrderAllocationState.RELEASED}) {
      org.mockito.Mockito.reset(orderMapper, tossPaymentClient);
      OrderRecord paidLateOrder =
          sampleOrder(
              OrderStatus.PAID,
              PaymentProvider.TOSS_TEST,
              PaymentStatus.SUCCEEDED,
              state,
              27_000L,
              PAYMENT_KEY,
              EXPIRES_UTC,
              CREATED_UTC,
              "SYSTEM_LATE_APPROVAL");
      OrderRecord cancellingLateOrder =
          sampleOrder(
              OrderStatus.PAID,
              PaymentProvider.TOSS_TEST,
              PaymentStatus.CANCELLING,
              state,
              27_000L,
              PAYMENT_KEY,
              EXPIRES_UTC,
              CREATED_UTC,
              "SYSTEM_LATE_APPROVAL");
      OrderRecord cancelledOrder =
          sampleOrder(
              OrderStatus.CANCELLED,
              PaymentProvider.TOSS_TEST,
              PaymentStatus.CANCELLED,
              OrderAllocationState.RELEASED,
              27_000L,
              PAYMENT_KEY,
              EXPIRES_UTC,
              CREATED_UTC,
              "SYSTEM_LATE_APPROVAL");

      when(orderMapper.findByIdAndBuyerId(901L, 7L))
          .thenReturn(Optional.of(paidLateOrder))
          .thenReturn(Optional.of(cancelledOrder));
      when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L))
          .thenReturn(Optional.of(paidLateOrder))
          .thenReturn(Optional.of(cancellingLateOrder));
      when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
      when(orderMapper.startOrderBuyerCancellation(901L, NOW_UTC)).thenReturn(1);
      doAnswer(
              inv -> {
                NewPaymentOperation op = inv.getArgument(0);
                op.setId(2691L);
                return 1;
              })
          .when(orderMapper)
          .insertPaymentOperation(any(NewPaymentOperation.class));
      when(orderMapper.lockSaleById(801L))
          .thenReturn(
              Optional.of(
                  new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 2, 0)));
      when(orderMapper.lockSaleMemberUsage(801L, 7L))
          .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 2, 0)));
      when(orderMapper.lockPaymentOperationById(2691L))
          .thenReturn(
              Optional.of(
                  new PaymentOperationRecord(
                      2691L,
                      901L,
                      "CANCEL",
                      "BUYER",
                      "req-retry",
                      "cancel-buyer-901-retry",
                      "IN_FLIGHT",
                      1,
                      NOW_UTC.plusSeconds(5),
                      null,
                      null,
                      null,
                      NOW_UTC,
                      NOW_UTC)));
      when(orderMapper.completeOrderCancellation(
              901L, PAYMENT_KEY, CREATED_UTC, NOW_UTC, "BUYER", NOW_UTC))
          .thenReturn(1);
      if (state == OrderAllocationState.HELD) {
        when(orderMapper.decrementSaleHeldQuantity(801L, 2)).thenReturn(1);
        when(orderMapper.decrementMemberHeldQuantity(801L, 7L, 2)).thenReturn(1);
      }
      when(orderMapper.updatePaymentOperationOutcome(
              2691L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC))
          .thenReturn(1);
      when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
      when(tossPaymentClient.cancelPayment(any())).thenReturn(TossCancelResult.cancelled(NOW_UTC));

      OrderPaymentResult result = orderPaymentService.cancelOrder(7L, "901");

      assertThat(result.pending()).isFalse();
      assertThat(result.response().result()).isEqualTo("CANCELLED");
      verify(orderMapper).startOrderBuyerCancellation(901L, NOW_UTC);
      verify(orderMapper)
          .insertPaymentOperation(
              org.mockito.ArgumentMatchers.argThat((NewPaymentOperation op) ->
                  op.getOrderId() == 901L
                      && "CANCEL".equals(op.getKind())
                      && "BUYER".equals(op.getOrigin())));
      if (state == OrderAllocationState.HELD) {
        verify(orderMapper, times(1)).decrementSaleHeldQuantity(801L, 2);
        verify(orderMapper, times(1)).decrementMemberHeldQuantity(801L, 7L, 2);
        verify(orderMapper, never()).decrementSaleSoldQuantity(anyLong(), anyInt());
      } else {
        verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
        verify(orderMapper, never()).decrementMemberHeldQuantity(anyLong(), anyLong(), anyInt());
        verify(orderMapper, never()).decrementSaleSoldQuantity(anyLong(), anyInt());
      }
    }

    // Re-rejection preserves SYSTEM_LATE_APPROVAL (clearCancelOrigin = false)
    org.mockito.Mockito.reset(orderMapper, tossPaymentClient);
    OrderRecord paidLateOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC,
            "SYSTEM_LATE_APPROVAL");
    OrderRecord cancellingLateOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentProvider.TOSS_TEST,
            PaymentStatus.CANCELLING,
            OrderAllocationState.HELD,
            27_000L,
            PAYMENT_KEY,
            EXPIRES_UTC,
            CREATED_UTC,
            "SYSTEM_LATE_APPROVAL");
    when(orderMapper.findByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(paidLateOrder));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L))
        .thenReturn(Optional.of(paidLateOrder))
        .thenReturn(Optional.of(cancellingLateOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(orderMapper.startOrderBuyerCancellation(901L, NOW_UTC)).thenReturn(1);
    doAnswer(
            inv -> {
              NewPaymentOperation op = inv.getArgument(0);
              op.setId(2692L);
              return 1;
            })
        .when(orderMapper)
        .insertPaymentOperation(any(NewPaymentOperation.class));
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 2, 0)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 2, 0)));
    when(orderMapper.lockPaymentOperationById(2692L))
        .thenReturn(
            Optional.of(
                new PaymentOperationRecord(
                    2692L,
                    901L,
                    "CANCEL",
                    "BUYER",
                    "req-retry-reject",
                    "cancel-buyer-901-reject",
                    "IN_FLIGHT",
                    1,
                    NOW_UTC.plusSeconds(5),
                    null,
                    null,
                    null,
                    NOW_UTC,
                    NOW_UTC)));
    when(orderMapper.restoreOrderAfterCancelRejected(901L, false, NOW_UTC)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            2692L, "FAILED", "NOT_CANCELABLE_PAYMENT", null, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findLatestPaymentOperation(901L)).thenReturn(Optional.empty());
    when(tossPaymentClient.cancelPayment(any()))
        .thenReturn(TossCancelResult.rejected("NOT_CANCELABLE_PAYMENT"));

    OrderPaymentResult rejectedResult = orderPaymentService.cancelOrder(7L, "901");

    assertThat(rejectedResult.pending()).isFalse();
    assertThat(rejectedResult.response().result()).isEqualTo("CONFIRMED");
    verify(orderMapper).restoreOrderAfterCancelRejected(901L, false, NOW_UTC);
    verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
    verify(orderMapper, never()).decrementSaleSoldQuantity(anyLong(), anyInt());
  }

  private void stubPhase1Start(OrderRecord readyOrder, long generatedOpId) {
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L)).thenReturn(Optional.of(readyOrder));
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(orderMapper.startOrderApproval(901L, PAYMENT_KEY, NOW_UTC)).thenReturn(1);
    doAnswer(
            inv -> {
              NewPaymentOperation op = inv.getArgument(0);
              op.setId(generatedOpId);
              return 1;
            })
        .when(orderMapper)
        .insertPaymentOperation(any(NewPaymentOperation.class));
  }

  private void stubPhase2Locks(OrderRecord approvingOrder, long operationId) {
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 2, 0)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 2, 0)));
    when(orderMapper.lockOrderByIdAndBuyerId(901L, 7L))
        .thenReturn(
            Optional.of(
                sampleOrder(
                    OrderStatus.PAYMENT_PENDING,
                    PaymentProvider.TOSS_TEST,
                    PaymentStatus.READY,
                    OrderAllocationState.HELD,
                    27_000L,
                    null,
                    EXPIRES_UTC,
                    null)))
        .thenReturn(Optional.of(approvingOrder));
    when(orderMapper.lockPaymentOperationById(operationId))
        .thenReturn(
            Optional.of(
                new PaymentOperationRecord(
                    operationId,
                    901L,
                    "APPROVE",
                    "BUYER",
                    "11111111-2222-3333-4444-555555555555",
                    "approve-901-key",
                    "IN_FLIGHT",
                    1,
                    NOW_UTC.plusSeconds(5),
                    null,
                    null,
                    null,
                    NOW_UTC,
                    NOW_UTC)));
  }

  private OrderRecord sampleOrder(
      OrderStatus status,
      PaymentProvider provider,
      PaymentStatus paymentStatus,
      OrderAllocationState allocationState,
      long totalAmount,
      String paymentKey,
      LocalDateTime expiresAt,
      LocalDateTime paidAt) {
    return sampleOrder(
        status,
        provider,
        paymentStatus,
        allocationState,
        totalAmount,
        paymentKey,
        expiresAt,
        paidAt,
        null);
  }

  private OrderRecord sampleOrder(
      OrderStatus status,
      PaymentProvider provider,
      PaymentStatus paymentStatus,
      OrderAllocationState allocationState,
      long totalAmount,
      String paymentKey,
      LocalDateTime expiresAt,
      LocalDateTime paidAt,
      String cancelOrigin) {
    return new OrderRecord(
        901L,
        501L,
        ORDER_NUMBER,
        801L,
        7L,
        "9a6800ca-a971-4a47-9b8d-d79d62c012c0",
        totalAmount == 0L ? 0L : 12_000L,
        2,
        totalAmount == 0L ? 0L : 3_000L,
        totalAmount,
        "{\"name\":\"아기 블록 기본 세트\"}",
        "결제 완료 후 2영업일 이내 출고합니다.",
        status,
        allocationState,
        expiresAt,
        paidAt,
        null,
        provider,
        paymentKey,
        paymentStatus,
        cancelOrigin,
        piiCipher.encrypt("김예시"),
        piiCipher.encrypt("01012345678"),
        "06236",
        piiCipher.encrypt("서울특별시 강남구 테헤란로 100"),
        piiCipher.encrypt("101동 1001호"),
        piiCipher.encrypt("문 앞에 놓아 주세요."),
        CREATED_UTC,
        NOW_UTC);
  }
}
