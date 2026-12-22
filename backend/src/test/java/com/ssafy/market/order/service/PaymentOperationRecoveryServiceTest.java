package com.ssafy.market.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.order.domain.NewPaymentOperation;
import com.ssafy.market.order.domain.OrderAllocationState;
import com.ssafy.market.order.domain.OrderRecord;
import com.ssafy.market.order.domain.OrderSaleLockTarget;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.PaymentOperationRecord;
import com.ssafy.market.order.domain.PaymentOperationRecoverySummary;
import com.ssafy.market.order.domain.PaymentProvider;
import com.ssafy.market.order.domain.PaymentStatus;
import com.ssafy.market.order.domain.SaleMemberUsage;
import com.ssafy.market.order.external.TossCancelCommand;
import com.ssafy.market.order.external.TossCancelResult;
import com.ssafy.market.order.external.TossPaymentClient;
import com.ssafy.market.order.external.TossPaymentLookupCommand;
import com.ssafy.market.order.external.TossPaymentLookupResult;
import com.ssafy.market.order.mapper.OrderMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class PaymentOperationRecoveryServiceTest {

  private static final Instant FIXED_NOW = Instant.parse("2026-12-14T01:05:00Z");
  private static final LocalDateTime NOW_UTC = LocalDateTime.of(2026, 12, 14, 1, 5, 0);
  private static final LocalDateTime CREATED_UTC = LocalDateTime.of(2026, 12, 14, 1, 0, 0);
  private static final LocalDateTime EXPIRES_UTC = LocalDateTime.of(2026, 12, 14, 1, 30, 0);
  private static final String ORDER_NUMBER = "TEST-20261214-000901";
  private static final String PAYMENT_KEY = "test_payment_key_demo_901";

  @Mock private OrderMapper orderMapper;
  @Mock private TossPaymentClient tossPaymentClient;

  private PaymentOperationRecoveryProperties properties;
  private PaymentOperationRecoveryService recoveryService;
  private AtomicBoolean inTransaction;

  @BeforeEach
  void setUp() {
    properties = PaymentOperationRecoveryProperties.defaults();
    Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    inTransaction = new AtomicBoolean(false);
    TransactionOperations trackingTx =
        new TransactionOperations() {
          @Override
          public <T> T execute(TransactionCallback<T> action) throws TransactionException {
            inTransaction.set(true);
            try {
              return action.doInTransaction(new SimpleTransactionStatus());
            } finally {
              inTransaction.set(false);
            }
          }
        };
    recoveryService =
        new PaymentOperationRecoveryService(
            orderMapper, tossPaymentClient, trackingTx, properties, clock);
  }

  @Test
  void recoversExpiredInFlightApproveOperationOutsideTxAndConvergesInCanonicalLockOrder() {
    OrderRecord approvingOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentStatus.APPROVING,
            OrderAllocationState.HELD,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    PaymentOperationRecord expiredLeaseOp =
        sampleOperation(11L, "APPROVE", "BUYER", "IN_FLIGHT", 1, NOW_UTC.minusSeconds(10));
    OrderRecord paidOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentStatus.SUCCEEDED,
            OrderAllocationState.SOLD,
            PAYMENT_KEY,
            EXPIRES_UTC,
            NOW_UTC.minusSeconds(5));

    when(orderMapper.findRecoverablePaymentOperationIds(NOW_UTC, properties.batchSize()))
        .thenReturn(List.of(11L));
    when(orderMapper.lockPaymentOperationById(11L)).thenReturn(Optional.of(expiredLeaseOp));
    when(orderMapper.claimPaymentOperationLease(11L, NOW_UTC.plusSeconds(30), NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findById(901L))
        .thenReturn(Optional.of(approvingOrder))
        .thenReturn(Optional.of(paidOrder));
    stubCanonicalFinalizeLocks(approvingOrder, expiredLeaseOp);
    when(orderMapper.completeOrderApproval(901L, NOW_UTC.minusSeconds(5), NOW_UTC)).thenReturn(1);
    when(orderMapper.moveSaleHeldToSold(801L, 2)).thenReturn(1);
    when(orderMapper.moveMemberHeldToPaid(801L, 7L, 2)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(11L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(tossPaymentClient.lookupPayment(any(TossPaymentLookupCommand.class)))
        .thenAnswer(inv -> {
          assertThat(inTransaction.get()).isFalse();
          return TossPaymentLookupResult.approved(PAYMENT_KEY, NOW_UTC.minusSeconds(5));
        });

    PaymentOperationRecoverySummary summary = recoveryService.recoverPendingOperations();

    assertThat(summary.scannedOperations()).isEqualTo(1);
    assertThat(summary.convergedOperations()).isEqualTo(1);
    assertThat(summary.deferredOperations()).isZero();

    InOrder canonicalLockOrder = inOrder(orderMapper);
    canonicalLockOrder.verify(orderMapper).lockSaleById(801L);
    canonicalLockOrder.verify(orderMapper).lockSaleMemberUsage(801L, 7L);
    canonicalLockOrder.verify(orderMapper).lockOrderById(901L);
    canonicalLockOrder.verify(orderMapper).lockPaymentOperationById(11L);
    verify(orderMapper)
        .updatePaymentOperationOutcome(11L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC);
  }

  @Test
  void failsApproveAndReleasesHeldAllocationOnceWhenLookupReturnsNotApproved() {
    OrderRecord approvingOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentStatus.APPROVING,
            OrderAllocationState.HELD,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    PaymentOperationRecord op =
        sampleOperation(12L, "APPROVE", "BUYER", "IN_FLIGHT", 1, NOW_UTC.minusSeconds(5));
    OrderRecord failedOrder =
        sampleOrder(
            OrderStatus.FAILED,
            PaymentStatus.FAILED,
            OrderAllocationState.RELEASED,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);

    when(orderMapper.lockPaymentOperationById(12L)).thenReturn(Optional.of(op));
    when(orderMapper.claimPaymentOperationLease(12L, NOW_UTC.plusSeconds(30), NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findById(901L))
        .thenReturn(Optional.of(approvingOrder))
        .thenReturn(Optional.of(failedOrder));
    stubCanonicalFinalizeLocks(approvingOrder, op);
    when(orderMapper.failOrderApproval(901L, NOW_UTC)).thenReturn(1);
    when(orderMapper.decrementSaleHeldQuantity(801L, 2)).thenReturn(1);
    when(orderMapper.decrementMemberHeldQuantity(801L, 7L, 2)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            12L, "FAILED", "NOT_FOUND_PAYMENT", null, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.notApproved("NOT_FOUND_PAYMENT"));

    PaymentOperationRecoveryService.RecoveryOutcome outcome =
        recoveryService.recoverOperationById(12L);

    assertThat(outcome).isEqualTo(PaymentOperationRecoveryService.RecoveryOutcome.CONVERGED);
    verify(orderMapper, times(1)).failOrderApproval(901L, NOW_UTC);
    verify(orderMapper, times(1)).decrementSaleHeldQuantity(801L, 2);
    verify(orderMapper, times(1)).decrementMemberHeldQuantity(801L, 7L, 2);
    verify(orderMapper)
        .updatePaymentOperationOutcome(12L, "FAILED", "NOT_FOUND_PAYMENT", null, NOW_UTC, NOW_UTC);
  }

  @Test
  void keepsApprovalUnknownWithExponentialBackoffAndNeverFailsAtHighAttemptCount() {
    assertThat(properties.computeNextCheckDelaySeconds(1)).isEqualTo(5);
    assertThat(properties.computeNextCheckDelaySeconds(2)).isEqualTo(10);
    assertThat(properties.computeNextCheckDelaySeconds(3)).isEqualTo(20);
    assertThat(properties.computeNextCheckDelaySeconds(4)).isEqualTo(40);
    assertThat(properties.computeNextCheckDelaySeconds(5)).isEqualTo(60);
    assertThat(properties.computeNextCheckDelaySeconds(10)).isEqualTo(60);

    OrderRecord unknownOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentStatus.APPROVAL_UNKNOWN,
            OrderAllocationState.HELD,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    PaymentOperationRecord opAttempt10 =
        sampleOperation(13L, "APPROVE", "BUYER", "UNKNOWN", 10, NOW_UTC.minusSeconds(5));

    when(orderMapper.lockPaymentOperationById(13L)).thenReturn(Optional.of(opAttempt10));
    when(orderMapper.claimPaymentOperationLease(13L, NOW_UTC.plusSeconds(30), NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findById(901L)).thenReturn(Optional.of(unknownOrder));
    stubCanonicalFinalizeLocks(unknownOrder, opAttempt10);
    when(orderMapper.markOrderApprovalUnknown(901L, NOW_UTC)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            13L, "UNKNOWN", "HTTP_500", NOW_UTC.plusSeconds(60), null, NOW_UTC))
        .thenReturn(1);
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.unknown("HTTP_500"));

    PaymentOperationRecoveryService.RecoveryOutcome outcome =
        recoveryService.recoverOperationById(13L);

    assertThat(outcome).isEqualTo(PaymentOperationRecoveryService.RecoveryOutcome.DEFERRED);
    verify(orderMapper).markOrderApprovalUnknown(901L, NOW_UTC);
    verify(orderMapper)
        .updatePaymentOperationOutcome(
            13L, "UNKNOWN", "HTTP_500", NOW_UTC.plusSeconds(60), null, NOW_UTC);
    verify(orderMapper, never()).failOrderApproval(anyLong(), any());
    verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
    verify(orderMapper, never()).decrementMemberHeldQuantity(anyLong(), anyLong(), anyInt());
  }

  @Test
  void marksLateApprovalCancellingAndEnqueuesSystemLateApprovalCancelOperation() {
    OrderRecord approvingOrder =
        sampleOrder(
            OrderStatus.PAYMENT_PENDING,
            PaymentStatus.APPROVING,
            OrderAllocationState.HELD,
            PAYMENT_KEY,
            EXPIRES_UTC,
            null);
    PaymentOperationRecord op =
        sampleOperation(14L, "APPROVE", "BUYER", "IN_FLIGHT", 1, NOW_UTC.minusSeconds(5));
    OrderRecord cancellingOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentStatus.CANCELLING,
            OrderAllocationState.HELD,
            PAYMENT_KEY,
            EXPIRES_UTC,
            EXPIRES_UTC.plusSeconds(10));

    when(orderMapper.lockPaymentOperationById(14L)).thenReturn(Optional.of(op));
    when(orderMapper.claimPaymentOperationLease(14L, NOW_UTC.plusSeconds(30), NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findById(901L))
        .thenReturn(Optional.of(approvingOrder))
        .thenReturn(Optional.of(cancellingOrder));
    stubCanonicalFinalizeLocks(approvingOrder, op);
    LocalDateTime lateApprovedAt = EXPIRES_UTC.plusSeconds(10);
    when(orderMapper.markOrderLateApprovalCancelling(901L, PAYMENT_KEY, lateApprovedAt, NOW_UTC))
        .thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(14L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findActivePaymentOperationKinds(901L)).thenReturn(List.of());
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(PAYMENT_KEY, lateApprovedAt));

    PaymentOperationRecoveryService.RecoveryOutcome outcome =
        recoveryService.recoverOperationById(14L);

    assertThat(outcome).isEqualTo(PaymentOperationRecoveryService.RecoveryOutcome.CONVERGED);
    verify(orderMapper).markOrderLateApprovalCancelling(901L, PAYMENT_KEY, lateApprovedAt, NOW_UTC);
    verify(orderMapper)
        .updatePaymentOperationOutcome(14L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC);
    verify(orderMapper)
        .insertPaymentOperation(
            argThat((NewPaymentOperation newOp) ->
                newOp.getOrderId() == 901L
                    && "CANCEL".equals(newOp.getKind())
                    && "SYSTEM_LATE_APPROVAL".equals(newOp.getOrigin())
                    && "PENDING".equals(newOp.getStatus())));
  }

  @Test
  void convergesCancelWhenLookupIsAlreadyCancelledAcrossSoldHeldAndReleasedAllocations() {
    for (OrderAllocationState state :
        new OrderAllocationState[] {
          OrderAllocationState.SOLD, OrderAllocationState.HELD, OrderAllocationState.RELEASED
        }) {
      org.mockito.Mockito.reset(orderMapper, tossPaymentClient);
      OrderRecord cancellingOrder =
          sampleOrder(
              OrderStatus.PAID,
              PaymentStatus.CANCELLING,
              state,
              PAYMENT_KEY,
              EXPIRES_UTC,
              NOW_UTC.minusMinutes(1));
      PaymentOperationRecord cancelOp = sampleOperation(15L, "CANCEL", "BUYER", "PENDING", 0, null);
      OrderRecord cancelledOrder =
          sampleOrder(
              OrderStatus.CANCELLED,
              PaymentStatus.CANCELLED,
              OrderAllocationState.RELEASED,
              PAYMENT_KEY,
              EXPIRES_UTC,
              NOW_UTC.minusMinutes(1));

      when(orderMapper.lockPaymentOperationById(15L)).thenReturn(Optional.of(cancelOp));
      when(orderMapper.claimPaymentOperationLease(15L, NOW_UTC.plusSeconds(30), NOW_UTC))
          .thenReturn(1);
      when(orderMapper.findById(901L))
          .thenReturn(Optional.of(cancellingOrder))
          .thenReturn(Optional.of(cancelledOrder));
      stubCanonicalFinalizeLocks(cancellingOrder, cancelOp);
      when(orderMapper.completeOrderCancellation(
              eq(901L), eq(PAYMENT_KEY), any(), any(), eq("BUYER"), eq(NOW_UTC)))
          .thenReturn(1);
      if (state == OrderAllocationState.SOLD) {
        when(orderMapper.decrementSaleSoldQuantity(801L, 2)).thenReturn(1);
        when(orderMapper.decrementMemberPaidQuantity(801L, 7L, 2)).thenReturn(1);
      } else if (state == OrderAllocationState.HELD) {
        when(orderMapper.decrementSaleHeldQuantity(801L, 2)).thenReturn(1);
        when(orderMapper.decrementMemberHeldQuantity(801L, 7L, 2)).thenReturn(1);
      }
      when(orderMapper.updatePaymentOperationOutcome(
              15L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC))
          .thenReturn(1);
      when(tossPaymentClient.lookupPayment(any()))
          .thenReturn(
              TossPaymentLookupResult.cancelled(
                  PAYMENT_KEY, NOW_UTC.minusMinutes(1), NOW_UTC.minusSeconds(2)));

      PaymentOperationRecoveryService.RecoveryOutcome outcome =
          recoveryService.recoverOperationById(15L);

      assertThat(outcome).isEqualTo(PaymentOperationRecoveryService.RecoveryOutcome.CONVERGED);
      verify(tossPaymentClient, never()).cancelPayment(any());
      verify(orderMapper)
          .completeOrderCancellation(
              eq(901L), eq(PAYMENT_KEY), any(), any(), eq("BUYER"), eq(NOW_UTC));
      verify(orderMapper)
          .updatePaymentOperationOutcome(15L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC);
      if (state == OrderAllocationState.SOLD) {
        verify(orderMapper, times(1)).decrementSaleSoldQuantity(801L, 2);
        verify(orderMapper, times(1)).decrementMemberPaidQuantity(801L, 7L, 2);
        verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
      } else if (state == OrderAllocationState.HELD) {
        verify(orderMapper, times(1)).decrementSaleHeldQuantity(801L, 2);
        verify(orderMapper, times(1)).decrementMemberHeldQuantity(801L, 7L, 2);
        verify(orderMapper, never()).decrementSaleSoldQuantity(anyLong(), anyInt());
      } else {
        verify(orderMapper, never()).decrementSaleSoldQuantity(anyLong(), anyInt());
        verify(orderMapper, never()).decrementMemberPaidQuantity(anyLong(), anyLong(), anyInt());
        verify(orderMapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
        verify(orderMapper, never()).decrementMemberHeldQuantity(anyLong(), anyLong(), anyInt());
      }
    }
  }

  @Test
  void callsCancelPaymentWithSameIdempotencyKeyAndHandlesCancelledRejectedAndUnknown() {
    // 1) APPROVED -> cancelPayment CANCELLED
    OrderRecord cancellingOrder =
        sampleOrder(
            OrderStatus.PAID,
            PaymentStatus.CANCELLING,
            OrderAllocationState.SOLD,
            PAYMENT_KEY,
            EXPIRES_UTC,
            NOW_UTC.minusMinutes(1));
    PaymentOperationRecord cancelOp = sampleOperation(16L, "CANCEL", "BUYER", "PENDING", 0, null);
    OrderRecord cancelledOrder =
        sampleOrder(
            OrderStatus.CANCELLED,
            PaymentStatus.CANCELLED,
            OrderAllocationState.RELEASED,
            PAYMENT_KEY,
            EXPIRES_UTC,
            NOW_UTC.minusMinutes(1));

    when(orderMapper.lockPaymentOperationById(16L)).thenReturn(Optional.of(cancelOp));
    when(orderMapper.claimPaymentOperationLease(16L, NOW_UTC.plusSeconds(30), NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findById(901L))
        .thenReturn(Optional.of(cancellingOrder))
        .thenReturn(Optional.of(cancelledOrder));
    stubCanonicalFinalizeLocks(cancellingOrder, cancelOp);
    when(orderMapper.completeOrderCancellation(
            eq(901L), eq(PAYMENT_KEY), any(), any(), eq("BUYER"), eq(NOW_UTC)))
        .thenReturn(1);
    when(orderMapper.decrementSaleSoldQuantity(801L, 2)).thenReturn(1);
    when(orderMapper.decrementMemberPaidQuantity(801L, 7L, 2)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(16L, "SUCCEEDED", null, null, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(PAYMENT_KEY, NOW_UTC.minusMinutes(1)));
    when(tossPaymentClient.cancelPayment(
            argThat((TossCancelCommand cmd) ->
                "op-idem-16".equals(cmd.idempotencyKey())
                    && PAYMENT_KEY.equals(cmd.paymentKey())
                    && cmd.cancelAmount() == 27_000L)))
        .thenReturn(TossCancelResult.cancelled(NOW_UTC));

    assertThat(recoveryService.recoverOperationById(16L))
        .isEqualTo(PaymentOperationRecoveryService.RecoveryOutcome.CONVERGED);

    // 2) APPROVED -> cancelPayment REJECTED -> restoreOrderAfterCancelRejected + FAILED
    org.mockito.Mockito.reset(orderMapper, tossPaymentClient);
    when(orderMapper.lockPaymentOperationById(16L)).thenReturn(Optional.of(cancelOp));
    when(orderMapper.claimPaymentOperationLease(16L, NOW_UTC.plusSeconds(30), NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findById(901L)).thenReturn(Optional.of(cancellingOrder));
    stubCanonicalFinalizeLocks(cancellingOrder, cancelOp);
    when(orderMapper.restoreOrderAfterCancelRejected(901L, true, NOW_UTC)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            16L, "FAILED", "NOT_CANCELABLE_AMOUNT", null, NOW_UTC, NOW_UTC))
        .thenReturn(1);
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(PAYMENT_KEY, NOW_UTC.minusMinutes(1)));
    when(tossPaymentClient.cancelPayment(any()))
        .thenReturn(TossCancelResult.rejected("NOT_CANCELABLE_AMOUNT"));

    assertThat(recoveryService.recoverOperationById(16L))
        .isEqualTo(PaymentOperationRecoveryService.RecoveryOutcome.CONVERGED);
    verify(orderMapper).restoreOrderAfterCancelRejected(901L, true, NOW_UTC);
    verify(orderMapper)
        .updatePaymentOperationOutcome(
            16L, "FAILED", "NOT_CANCELABLE_AMOUNT", null, NOW_UTC, NOW_UTC);

    // 3) APPROVED -> cancelPayment UNKNOWN -> markOrderCancelUnknown + UNKNOWN
    org.mockito.Mockito.reset(orderMapper, tossPaymentClient);
    PaymentOperationRecord attempt1CancelOp =
        sampleOperation(16L, "CANCEL", "BUYER", "UNKNOWN", 1, NOW_UTC.minusSeconds(5));
    when(orderMapper.lockPaymentOperationById(16L)).thenReturn(Optional.of(attempt1CancelOp));
    when(orderMapper.claimPaymentOperationLease(16L, NOW_UTC.plusSeconds(30), NOW_UTC))
        .thenReturn(1);
    when(orderMapper.findById(901L)).thenReturn(Optional.of(cancellingOrder));
    stubCanonicalFinalizeLocks(cancellingOrder, attempt1CancelOp);
    when(orderMapper.markOrderCancelUnknown(901L, NOW_UTC)).thenReturn(1);
    when(orderMapper.updatePaymentOperationOutcome(
            16L, "UNKNOWN", "HTTP_500", NOW_UTC.plusSeconds(5), null, NOW_UTC))
        .thenReturn(1);
    when(tossPaymentClient.lookupPayment(any()))
        .thenReturn(TossPaymentLookupResult.approved(PAYMENT_KEY, NOW_UTC.minusMinutes(1)));
    when(tossPaymentClient.cancelPayment(any())).thenReturn(TossCancelResult.unknown("HTTP_500"));

    assertThat(recoveryService.recoverOperationById(16L))
        .isEqualTo(PaymentOperationRecoveryService.RecoveryOutcome.DEFERRED);
    verify(orderMapper).markOrderCancelUnknown(901L, NOW_UTC);
    verify(orderMapper)
        .updatePaymentOperationOutcome(
            16L, "UNKNOWN", "HTTP_500", NOW_UTC.plusSeconds(5), null, NOW_UTC);
  }

  @Test
  void skipsOperationWhenActiveLeaseHasNotExpired() {
    PaymentOperationRecord activeLeaseOp =
        sampleOperation(17L, "APPROVE", "BUYER", "IN_FLIGHT", 1, NOW_UTC.plusSeconds(15));
    when(orderMapper.lockPaymentOperationById(17L)).thenReturn(Optional.of(activeLeaseOp));

    PaymentOperationRecoveryService.RecoveryOutcome outcome =
        recoveryService.recoverOperationById(17L);

    assertThat(outcome).isEqualTo(PaymentOperationRecoveryService.RecoveryOutcome.SKIPPED);
    verify(orderMapper, never()).claimPaymentOperationLease(anyLong(), any(), any());
    verify(tossPaymentClient, never()).lookupPayment(any());
  }

  private void stubCanonicalFinalizeLocks(OrderRecord order, PaymentOperationRecord op) {
    when(orderMapper.lockSaleById(801L))
        .thenReturn(
            Optional.of(
                new OrderSaleLockTarget(801L, 20L, 100L, 10L, 12_000L, 3_000L, "출고 안내", 2, 0)));
    when(orderMapper.lockSaleMemberUsage(801L, 7L))
        .thenReturn(Optional.of(new SaleMemberUsage(801L, 7L, 2, 0)));
    when(orderMapper.lockOrderById(901L)).thenReturn(Optional.of(order));
    when(orderMapper.lockPaymentOperationById(op.id())).thenReturn(Optional.of(op));
  }

  private PaymentOperationRecord sampleOperation(
      long id,
      String kind,
      String origin,
      String status,
      int attemptCount,
      LocalDateTime leaseUntil) {
    return new PaymentOperationRecord(
        id,
        901L,
        kind,
        origin,
        "11111111-2222-3333-4444-555555555555",
        "op-idem-" + id,
        status,
        attemptCount,
        NOW_UTC,
        leaseUntil,
        null,
        null,
        CREATED_UTC,
        NOW_UTC);
  }

  private OrderRecord sampleOrder(
      OrderStatus status,
      PaymentStatus paymentStatus,
      OrderAllocationState allocationState,
      String paymentKey,
      LocalDateTime expiresAt,
      LocalDateTime paidAt) {
    return new OrderRecord(
        901L,
        501L,
        ORDER_NUMBER,
        801L,
        7L,
        "9a6800ca-a971-4a47-9b8d-d79d62c012c0",
        12_000L,
        2,
        3_000L,
        27_000L,
        "{\"name\":\"아기 블록 기본 세트\"}",
        "결제 완료 후 2영업일 이내 출고합니다.",
        status,
        allocationState,
        expiresAt,
        paidAt,
        null,
        PaymentProvider.TOSS_TEST,
        paymentKey,
        paymentStatus,
        null,
        "enc-name",
        "enc-phone",
        "06236",
        "enc-road",
        "enc-detail",
        "enc-req",
        CREATED_UTC,
        NOW_UTC);
  }
}
