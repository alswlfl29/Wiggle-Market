package com.ssafy.market.order.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.order.domain.NewPaymentOperation;
import com.ssafy.market.order.domain.OrderAllocationState;
import com.ssafy.market.order.domain.OrderRecord;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.PaymentOperationRecord;
import com.ssafy.market.order.domain.PaymentOperationRecoverySummary;
import com.ssafy.market.order.domain.PaymentStatus;
import com.ssafy.market.order.external.TossCancelCommand;
import com.ssafy.market.order.external.TossCancelResult;
import com.ssafy.market.order.external.TossPaymentClient;
import com.ssafy.market.order.external.TossPaymentLookupCommand;
import com.ssafy.market.order.external.TossPaymentLookupResult;
import com.ssafy.market.order.mapper.OrderMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
public class PaymentOperationRecoveryService {

  private static final Logger log = LoggerFactory.getLogger(PaymentOperationRecoveryService.class);

  private static final int MAX_LOCK_RETRY_ATTEMPTS = 3;
  private static final int MAX_PROVIDER_ERROR_CODE_LENGTH = 100;
  private static final String OPERATION_KIND_APPROVE = "APPROVE";
  private static final String OPERATION_KIND_CANCEL = "CANCEL";
  private static final String OPERATION_ORIGIN_BUYER = "BUYER";
  private static final String OPERATION_ORIGIN_SYSTEM_LATE_APPROVAL = "SYSTEM_LATE_APPROVAL";
  private static final String OPERATION_STATUS_PENDING = "PENDING";
  private static final String OPERATION_STATUS_SUCCEEDED = "SUCCEEDED";
  private static final String OPERATION_STATUS_FAILED = "FAILED";
  private static final String OPERATION_STATUS_UNKNOWN = "UNKNOWN";
  private static final String LATE_APPROVAL_CANCEL_REASON = "결제 가능 기한 만료 후 지연 승인 자동 취소";
  private static final String BUYER_CANCEL_REASON = "구매자 전체 취소";

  private final OrderMapper orderMapper;
  private final TossPaymentClient tossPaymentClient;
  private final TransactionOperations transactionOperations;
  private final PaymentOperationRecoveryProperties properties;
  private final Clock clock;

  public PaymentOperationRecoverySummary recoverPendingOperations() {
    LocalDateTime nowUtc = currentUtcNow();
    List<Long> operationIds =
        orderMapper.findRecoverablePaymentOperationIds(nowUtc, properties.batchSize());

    int converged = 0;
    int deferred = 0;
    for (Long operationId : operationIds) {
      if (operationId == null) {
        continue;
      }
      try {
        RecoveryOutcome outcome = recoverOperationById(operationId);
        if (outcome == RecoveryOutcome.CONVERGED) {
          converged++;
        } else if (outcome == RecoveryOutcome.DEFERRED) {
          deferred++;
        }
      } catch (RuntimeException ex) {
        log.warn(
            "Payment operation recovery skipped due to unexpected error: operationId={}, exception={}",
            operationId,
            ex.getClass().getSimpleName());
        deferred++;
      }
    }
    return new PaymentOperationRecoverySummary(operationIds.size(), converged, deferred);
  }

  public RecoveryOutcome recoverOperationById(long operationId) {
    ClaimedOperation claimed = claimOperationWithRetry(operationId);
    if (claimed == null) {
      return RecoveryOutcome.SKIPPED;
    }
    ReconcileOutcome outcome = executeExternalAndFinalize(claimed);
    return outcome.converged() ? RecoveryOutcome.CONVERGED : RecoveryOutcome.DEFERRED;
  }

  public OrderReconcileResult reconcileActiveOperationForOrder(long orderId) {
    Optional<PaymentOperationRecord> activeOpOpt =
        orderMapper.findLatestActivePaymentOperation(orderId);
    if (activeOpOpt.isEmpty()) {
      OrderRecord order =
          orderMapper
              .findById(orderId)
              .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
      return new OrderReconcileResult(
          order, computeFallbackNextCheckSeconds(null, currentUtcNow()));
    }

    PaymentOperationRecord activeOp = activeOpOpt.get();
    ClaimedOperation claimed = claimOperationWithRetry(activeOp.id());
    if (claimed == null) {
      OrderRecord refreshed =
          orderMapper
              .findById(orderId)
              .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
      PaymentOperationRecord latestActive =
          orderMapper.findLatestActivePaymentOperation(orderId).orElse(activeOp);
      return new OrderReconcileResult(
          refreshed, computeNextCheckAfterSeconds(latestActive, currentUtcNow()));
    }

    ReconcileOutcome outcome = executeExternalAndFinalize(claimed);
    return new OrderReconcileResult(outcome.order(), outcome.nextCheckAfterSeconds());
  }

  public int computeNextCheckAfterSeconds(PaymentOperationRecord activeOp, LocalDateTime nowUtc) {
    if (activeOp == null) {
      return properties.baseCheckDelaySeconds();
    }
    if (activeOp.nextCheckAt() != null && activeOp.nextCheckAt().isAfter(nowUtc)) {
      long seconds = Duration.between(nowUtc, activeOp.nextCheckAt()).getSeconds();
      return clampDelaySeconds(seconds);
    }
    return properties.computeNextCheckDelaySeconds(activeOp.attemptCount());
  }

  private int computeFallbackNextCheckSeconds(PaymentOperationRecord op, LocalDateTime nowUtc) {
    return computeNextCheckAfterSeconds(op, nowUtc);
  }

  private ClaimedOperation claimOperationWithRetry(long operationId) {
    for (int attempt = 1; attempt <= MAX_LOCK_RETRY_ATTEMPTS; attempt++) {
      try {
        return transactionOperations.execute(status -> claimOperationAtomically(operationId));
      } catch (PessimisticLockingFailureException ex) {
        if (attempt == MAX_LOCK_RETRY_ATTEMPTS) {
          return null;
        }
      }
    }
    return null;
  }

  private ClaimedOperation claimOperationAtomically(long operationId) {
    Optional<PaymentOperationRecord> lockedOpt = orderMapper.lockPaymentOperationById(operationId);
    if (lockedOpt.isEmpty()) {
      return null;
    }
    PaymentOperationRecord operation = lockedOpt.get();
    if (isTerminalOperationStatus(operation.status())) {
      return null;
    }

    LocalDateTime nowUtc = currentUtcNow();
    LocalDateTime effectiveUpdatedAt =
        nowUtc.isBefore(operation.createdAt()) ? operation.createdAt() : nowUtc;
    if (operation.leaseUntil() != null && operation.leaseUntil().isAfter(effectiveUpdatedAt)) {
      return null;
    }

    LocalDateTime leaseUntil = effectiveUpdatedAt.plusSeconds(properties.leaseSeconds());
    int updated =
        orderMapper.claimPaymentOperationLease(operation.id(), leaseUntil, effectiveUpdatedAt);
    if (updated != 1) {
      return null;
    }

    OrderRecord order = orderMapper.findById(operation.orderId()).orElse(null);
    if (order == null) {
      return null;
    }

    return new ClaimedOperation(
        operation.id(),
        operation.orderId(),
        operation.kind(),
        operation.origin(),
        operation.idempotencyKey(),
        operation.attemptCount() + 1,
        operation.createdAt(),
        order.saleId(),
        order.buyerId(),
        order.orderNumber(),
        order.paymentKey(),
        order.totalAmount());
  }

  private ReconcileOutcome executeExternalAndFinalize(ClaimedOperation claimed) {
    if (OPERATION_KIND_APPROVE.equals(claimed.kind())) {
      TossPaymentLookupResult lookupResult = callLookupSafely(claimed);
      return finalizeApproveWithRetry(claimed, lookupResult);
    }
    if (OPERATION_KIND_CANCEL.equals(claimed.kind())) {
      TossPaymentLookupResult lookupResult = callLookupSafely(claimed);
      TossCancelResult cancelResult = null;
      if (lookupResult.outcome()
              == com.ssafy.market.order.external.TossPaymentLookupOutcome.APPROVED
          && claimed.paymentKey() != null
          && !claimed.paymentKey().isBlank()) {
        cancelResult = callCancelSafely(claimed);
      }
      return finalizeCancelWithRetry(claimed, lookupResult, cancelResult);
    }
    OrderRecord order =
        orderMapper
            .findById(claimed.orderId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    return new ReconcileOutcome(order, false, properties.baseCheckDelaySeconds());
  }

  private TossPaymentLookupResult callLookupSafely(ClaimedOperation claimed) {
    try {
      return tossPaymentClient.lookupPayment(
          new TossPaymentLookupCommand(
              claimed.paymentKey(), claimed.orderNumber(), claimed.amount()));
    } catch (RuntimeException ex) {
      log.warn(
          "Unexpected runtime error during Toss lookup: orderId={}, operationId={}, exception={}",
          claimed.orderId(),
          claimed.operationId(),
          ex.getClass().getSimpleName());
      return TossPaymentLookupResult.unknown("CLIENT_RUNTIME_ERROR");
    }
  }

  private TossCancelResult callCancelSafely(ClaimedOperation claimed) {
    String reason =
        OPERATION_ORIGIN_SYSTEM_LATE_APPROVAL.equals(claimed.origin())
            ? LATE_APPROVAL_CANCEL_REASON
            : BUYER_CANCEL_REASON;
    try {
      return tossPaymentClient.cancelPayment(
          new TossCancelCommand(
              claimed.paymentKey(),
              claimed.orderNumber(),
              claimed.amount(),
              reason,
              claimed.idempotencyKey()));
    } catch (RuntimeException ex) {
      log.warn(
          "Unexpected runtime error during Toss cancel: orderId={}, operationId={}, exception={}",
          claimed.orderId(),
          claimed.operationId(),
          ex.getClass().getSimpleName());
      return TossCancelResult.unknown("CLIENT_RUNTIME_ERROR");
    }
  }

  private ReconcileOutcome finalizeApproveWithRetry(
      ClaimedOperation claimed, TossPaymentLookupResult lookupResult) {
    for (int attempt = 1; attempt <= MAX_LOCK_RETRY_ATTEMPTS; attempt++) {
      try {
        return Objects.requireNonNull(
            transactionOperations.execute(
                status -> finalizeApproveAtomically(claimed, lookupResult)));
      } catch (PessimisticLockingFailureException ex) {
        if (attempt == MAX_LOCK_RETRY_ATTEMPTS) {
          throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
      }
    }
    throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
  }

  private ReconcileOutcome finalizeApproveAtomically(
      ClaimedOperation claimed, TossPaymentLookupResult lookupResult) {
    // Lock order: sales -> sale_member_usage -> orders -> payment_operations
    orderMapper
        .lockSaleById(claimed.saleId())
        .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    orderMapper
        .lockSaleMemberUsage(claimed.saleId(), claimed.buyerId())
        .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    OrderRecord order =
        orderMapper
            .lockOrderById(claimed.orderId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    PaymentOperationRecord operation =
        orderMapper
            .lockPaymentOperationById(claimed.operationId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    if (isTerminalOperationStatus(operation.status())) {
      return new ReconcileOutcome(order, true, null);
    }

    LocalDateTime nowUtc = currentUtcNow();
    LocalDateTime effectiveUpdatedAt =
        nowUtc.isBefore(operation.createdAt()) ? operation.createdAt() : nowUtc;
    String errorCode = truncateErrorCode(lookupResult.providerErrorCode());

    switch (lookupResult.outcome()) {
      case APPROVED -> {
        if (order.status() == OrderStatus.CANCELLED) {
          // Do not revert an already cancelled order back to PAID.
          updateOperationOrThrow(
              operation.id(),
              OPERATION_STATUS_FAILED,
              "ALREADY_CANCELLED",
              null,
              effectiveUpdatedAt,
              effectiveUpdatedAt);
          return new ReconcileOutcome(refreshOrder(order.id()), true, null);
        }
        if (order.status() == OrderStatus.PAID) {
          updateOperationOrThrow(
              operation.id(),
              OPERATION_STATUS_SUCCEEDED,
              null,
              null,
              effectiveUpdatedAt,
              effectiveUpdatedAt);
          return new ReconcileOutcome(refreshOrder(order.id()), true, null);
        }

        LocalDateTime approvedAt = lookupResult.approvedAtUtc();
        String resolvedPaymentKey =
            lookupResult.paymentKey() != null && !lookupResult.paymentKey().isBlank()
                ? lookupResult.paymentKey()
                : order.paymentKey();
        if (resolvedPaymentKey == null || resolvedPaymentKey.isBlank() || approvedAt == null) {
          if (order.status() == OrderStatus.PAYMENT_PENDING
              && (order.paymentStatus() == PaymentStatus.APPROVING
                  || order.paymentStatus() == PaymentStatus.APPROVAL_UNKNOWN)) {
            int orderUpdated = orderMapper.markOrderApprovalUnknown(order.id(), effectiveUpdatedAt);
            if (orderUpdated != 1) {
              throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
            }
          }
          int delaySeconds = properties.computeNextCheckDelaySeconds(operation.attemptCount());
          updateOperationOrThrow(
              operation.id(),
              OPERATION_STATUS_UNKNOWN,
              "UNTRUSTED_APPROVAL_METADATA",
              effectiveUpdatedAt.plusSeconds(delaySeconds),
              null,
              effectiveUpdatedAt);
          return new ReconcileOutcome(refreshOrder(order.id()), false, delaySeconds);
        }
        LocalDateTime paidAt =
            approvedAt.isBefore(order.createdAt()) ? order.createdAt() : approvedAt;
        boolean lateApproval =
            !approvedAt.isBefore(order.expiresAt())
                || order.status() == OrderStatus.EXPIRED
                || order.allocationState() != OrderAllocationState.HELD;

        if (!lateApproval
            && order.status() == OrderStatus.PAYMENT_PENDING
            && order.allocationState() == OrderAllocationState.HELD) {
          int orderUpdated =
              orderMapper.completeOrderApproval(order.id(), paidAt, effectiveUpdatedAt);
          int saleUpdated = orderMapper.moveSaleHeldToSold(order.saleId(), order.quantity());
          int memberUpdated =
              orderMapper.moveMemberHeldToPaid(order.saleId(), order.buyerId(), order.quantity());
          if (orderUpdated != 1 || saleUpdated != 1 || memberUpdated != 1) {
            throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
          }
          updateOperationOrThrow(
              operation.id(),
              OPERATION_STATUS_SUCCEEDED,
              null,
              null,
              effectiveUpdatedAt,
              effectiveUpdatedAt);
          return new ReconcileOutcome(refreshOrder(order.id()), true, null);
        }

        // Late approval: keep current allocation_state (HELD or RELEASED) and schedule
        // SYSTEM_LATE_APPROVAL full cancellation.
        int orderUpdated =
            orderMapper.markOrderLateApprovalCancelling(
                order.id(), resolvedPaymentKey, paidAt, effectiveUpdatedAt);
        if (orderUpdated != 1) {
          throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
        }
        updateOperationOrThrow(
            operation.id(),
            OPERATION_STATUS_SUCCEEDED,
            null,
            null,
            effectiveUpdatedAt,
            effectiveUpdatedAt);
        ensureSystemLateApprovalCancelOperation(order.id(), effectiveUpdatedAt);
        return new ReconcileOutcome(
            refreshOrder(order.id()), true, properties.baseCheckDelaySeconds());
      }
      case NOT_APPROVED -> {
        if (order.status() == OrderStatus.PAYMENT_PENDING
            && order.allocationState() == OrderAllocationState.HELD) {
          int orderUpdated = orderMapper.failOrderApproval(order.id(), effectiveUpdatedAt);
          int saleUpdated = orderMapper.decrementSaleHeldQuantity(order.saleId(), order.quantity());
          int memberUpdated =
              orderMapper.decrementMemberHeldQuantity(
                  order.saleId(), order.buyerId(), order.quantity());
          if (orderUpdated != 1 || saleUpdated != 1 || memberUpdated != 1) {
            throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
          }
        }
        updateOperationOrThrow(
            operation.id(),
            OPERATION_STATUS_FAILED,
            errorCode,
            null,
            effectiveUpdatedAt,
            effectiveUpdatedAt);
        return new ReconcileOutcome(refreshOrder(order.id()), true, null);
      }
      case CANCELLED -> {
        if (order.status() != OrderStatus.CANCELLED) {
          LocalDateTime paidAt =
              order.paidAt() != null
                  ? order.paidAt()
                  : resolvePaidAt(
                      lookupResult.approvedAtUtc(), order.createdAt(), effectiveUpdatedAt);
          LocalDateTime cancelledAt =
              resolveCancelledAt(lookupResult.cancelledAtUtc(), paidAt, effectiveUpdatedAt);
          String resolvedPaymentKey =
              lookupResult.paymentKey() != null && !lookupResult.paymentKey().isBlank()
                  ? lookupResult.paymentKey()
                  : order.paymentKey();
          int orderUpdated =
              orderMapper.completeOrderCancellation(
                  order.id(),
                  resolvedPaymentKey,
                  paidAt,
                  cancelledAt,
                  OPERATION_ORIGIN_SYSTEM_LATE_APPROVAL,
                  effectiveUpdatedAt);
          if (orderUpdated != 1) {
            throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
          }
          releaseOrderAllocationOnce(order);
        }
        updateOperationOrThrow(
            operation.id(),
            OPERATION_STATUS_FAILED,
            "ALREADY_CANCELLED",
            null,
            effectiveUpdatedAt,
            effectiveUpdatedAt);
        return new ReconcileOutcome(refreshOrder(order.id()), true, null);
      }
      case UNKNOWN -> {
        if (order.status() == OrderStatus.PAYMENT_PENDING
            && (order.paymentStatus() == PaymentStatus.APPROVING
                || order.paymentStatus() == PaymentStatus.APPROVAL_UNKNOWN)) {
          int orderUpdated = orderMapper.markOrderApprovalUnknown(order.id(), effectiveUpdatedAt);
          if (orderUpdated != 1) {
            throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
          }
        }
        int delaySeconds = properties.computeNextCheckDelaySeconds(operation.attemptCount());
        updateOperationOrThrow(
            operation.id(),
            OPERATION_STATUS_UNKNOWN,
            errorCode,
            effectiveUpdatedAt.plusSeconds(delaySeconds),
            null,
            effectiveUpdatedAt);
        return new ReconcileOutcome(refreshOrder(order.id()), false, delaySeconds);
      }
    }
    throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
  }

  private ReconcileOutcome finalizeCancelWithRetry(
      ClaimedOperation claimed,
      TossPaymentLookupResult lookupResult,
      TossCancelResult cancelResult) {
    for (int attempt = 1; attempt <= MAX_LOCK_RETRY_ATTEMPTS; attempt++) {
      try {
        return Objects.requireNonNull(
            transactionOperations.execute(
                status -> finalizeCancelAtomically(claimed, lookupResult, cancelResult)));
      } catch (PessimisticLockingFailureException ex) {
        if (attempt == MAX_LOCK_RETRY_ATTEMPTS) {
          throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
      }
    }
    throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
  }

  private ReconcileOutcome finalizeCancelAtomically(
      ClaimedOperation claimed,
      TossPaymentLookupResult lookupResult,
      TossCancelResult cancelResult) {
    // Lock order: sales -> sale_member_usage -> orders -> payment_operations
    orderMapper
        .lockSaleById(claimed.saleId())
        .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    orderMapper
        .lockSaleMemberUsage(claimed.saleId(), claimed.buyerId())
        .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    OrderRecord order =
        orderMapper
            .lockOrderById(claimed.orderId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    PaymentOperationRecord operation =
        orderMapper
            .lockPaymentOperationById(claimed.operationId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    if (isTerminalOperationStatus(operation.status())) {
      return new ReconcileOutcome(order, true, null);
    }

    LocalDateTime nowUtc = currentUtcNow();
    LocalDateTime effectiveUpdatedAt =
        nowUtc.isBefore(operation.createdAt()) ? operation.createdAt() : nowUtc;

    boolean externalCancelled =
        lookupResult.outcome() == com.ssafy.market.order.external.TossPaymentLookupOutcome.CANCELLED
            || (cancelResult != null
                && cancelResult.outcome()
                    == com.ssafy.market.order.external.TossCancelOutcome.CANCELLED);

    if (externalCancelled) {
      if (order.status() != OrderStatus.CANCELLED) {
        LocalDateTime paidAt =
            order.paidAt() != null
                ? order.paidAt()
                : resolvePaidAt(
                    lookupResult.approvedAtUtc(), order.createdAt(), effectiveUpdatedAt);
        LocalDateTime providerCancelledAt =
            cancelResult != null && cancelResult.cancelledAtUtc() != null
                ? cancelResult.cancelledAtUtc()
                : lookupResult.cancelledAtUtc();
        LocalDateTime cancelledAt =
            resolveCancelledAt(providerCancelledAt, paidAt, effectiveUpdatedAt);
        String resolvedPaymentKey =
            lookupResult.paymentKey() != null && !lookupResult.paymentKey().isBlank()
                ? lookupResult.paymentKey()
                : order.paymentKey();
        int orderUpdated =
            orderMapper.completeOrderCancellation(
                order.id(),
                resolvedPaymentKey,
                paidAt,
                cancelledAt,
                operation.origin(),
                effectiveUpdatedAt);
        if (orderUpdated != 1) {
          throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
        }
        releaseOrderAllocationOnce(order);
      }
      updateOperationOrThrow(
          operation.id(),
          OPERATION_STATUS_SUCCEEDED,
          null,
          null,
          effectiveUpdatedAt,
          effectiveUpdatedAt);
      return new ReconcileOutcome(refreshOrder(order.id()), true, null);
    }

    if (cancelResult != null
        && cancelResult.outcome() == com.ssafy.market.order.external.TossCancelOutcome.REJECTED) {
      if (order.status() == OrderStatus.PAID
          && (order.paymentStatus() == PaymentStatus.CANCELLING
              || order.paymentStatus() == PaymentStatus.CANCEL_UNKNOWN)) {
        boolean clearCancelOrigin =
            OPERATION_ORIGIN_BUYER.equals(operation.origin())
                && order.allocationState() == OrderAllocationState.SOLD
                && !OPERATION_ORIGIN_SYSTEM_LATE_APPROVAL.equals(order.cancelOrigin());
        int orderUpdated =
            orderMapper.restoreOrderAfterCancelRejected(
                order.id(), clearCancelOrigin, effectiveUpdatedAt);
        if (orderUpdated != 1) {
          throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
        }
      }
      updateOperationOrThrow(
          operation.id(),
          OPERATION_STATUS_FAILED,
          truncateErrorCode(cancelResult.providerErrorCode()),
          null,
          effectiveUpdatedAt,
          effectiveUpdatedAt);
      return new ReconcileOutcome(refreshOrder(order.id()), true, null);
    }

    // Cancel result remains unknown: keep CANCEL_UNKNOWN and schedule backoff check.
    if (order.status() == OrderStatus.PAID
        && (order.paymentStatus() == PaymentStatus.CANCELLING
            || order.paymentStatus() == PaymentStatus.CANCEL_UNKNOWN)) {
      int orderUpdated = orderMapper.markOrderCancelUnknown(order.id(), effectiveUpdatedAt);
      if (orderUpdated != 1) {
        throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
      }
    }
    String errorCode =
        cancelResult != null
            ? truncateErrorCode(cancelResult.providerErrorCode())
            : truncateErrorCode(lookupResult.providerErrorCode());
    int delaySeconds = properties.computeNextCheckDelaySeconds(operation.attemptCount());
    updateOperationOrThrow(
        operation.id(),
        OPERATION_STATUS_UNKNOWN,
        errorCode,
        effectiveUpdatedAt.plusSeconds(delaySeconds),
        null,
        effectiveUpdatedAt);
    return new ReconcileOutcome(refreshOrder(order.id()), false, delaySeconds);
  }

  void ensureSystemLateApprovalCancelOperation(long orderId, LocalDateTime nowUtc) {
    List<String> activeKinds = orderMapper.findActivePaymentOperationKinds(orderId);
    if (activeKinds.contains(OPERATION_KIND_CANCEL)) {
      return;
    }
    String requestId = UUID.randomUUID().toString();
    String idempotencyKey = "cancel-late-" + orderId + "-" + requestId;
    NewPaymentOperation cancelOperation =
        new NewPaymentOperation(
            orderId,
            OPERATION_KIND_CANCEL,
            OPERATION_ORIGIN_SYSTEM_LATE_APPROVAL,
            requestId,
            idempotencyKey,
            OPERATION_STATUS_PENDING,
            0,
            nowUtc,
            null,
            nowUtc);
    orderMapper.insertPaymentOperation(cancelOperation);
  }

  void releaseOrderAllocationOnce(OrderRecord order) {
    if (order.allocationState() == OrderAllocationState.SOLD) {
      int saleUpdated = orderMapper.decrementSaleSoldQuantity(order.saleId(), order.quantity());
      int memberUpdated =
          orderMapper.decrementMemberPaidQuantity(
              order.saleId(), order.buyerId(), order.quantity());
      if (saleUpdated != 1 || memberUpdated != 1) {
        throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
      }
    } else if (order.allocationState() == OrderAllocationState.HELD) {
      int saleUpdated = orderMapper.decrementSaleHeldQuantity(order.saleId(), order.quantity());
      int memberUpdated =
          orderMapper.decrementMemberHeldQuantity(
              order.saleId(), order.buyerId(), order.quantity());
      if (saleUpdated != 1 || memberUpdated != 1) {
        throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
      }
    }
  }

  private void updateOperationOrThrow(
      long operationId,
      String status,
      String providerErrorCode,
      LocalDateTime nextCheckAt,
      LocalDateTime finishedAt,
      LocalDateTime updatedAt) {
    int updated =
        orderMapper.updatePaymentOperationOutcome(
            operationId, status, providerErrorCode, nextCheckAt, finishedAt, updatedAt);
    if (updated != 1) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }
  }

  private OrderRecord refreshOrder(long orderId) {
    return orderMapper
        .findById(orderId)
        .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
  }

  private LocalDateTime currentUtcNow() {
    return LocalDateTime.ofInstant(
        Instant.now(clock).truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
  }

  private int clampDelaySeconds(long rawSeconds) {
    return (int)
        Math.min(
            properties.maxCheckDelaySeconds(),
            Math.max(properties.baseCheckDelaySeconds(), rawSeconds));
  }

  private static LocalDateTime resolvePaidAt(
      LocalDateTime providerApprovedAt, LocalDateTime orderCreatedAt, LocalDateTime fallbackNow) {
    LocalDateTime candidate = providerApprovedAt != null ? providerApprovedAt : fallbackNow;
    if (candidate.isBefore(orderCreatedAt)) {
      return fallbackNow.isBefore(orderCreatedAt) ? orderCreatedAt : fallbackNow;
    }
    return candidate;
  }

  private static LocalDateTime resolveCancelledAt(
      LocalDateTime providerCancelledAt, LocalDateTime paidAt, LocalDateTime fallbackNow) {
    LocalDateTime candidate = providerCancelledAt != null ? providerCancelledAt : fallbackNow;
    if (candidate.isBefore(paidAt)) {
      return fallbackNow.isBefore(paidAt) ? paidAt : fallbackNow;
    }
    return candidate;
  }

  private static boolean isTerminalOperationStatus(String status) {
    return OPERATION_STATUS_SUCCEEDED.equals(status) || OPERATION_STATUS_FAILED.equals(status);
  }

  private static String truncateErrorCode(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    String trimmed = raw.trim();
    return trimmed.length() > MAX_PROVIDER_ERROR_CODE_LENGTH
        ? trimmed.substring(0, MAX_PROVIDER_ERROR_CODE_LENGTH)
        : trimmed;
  }

  public enum RecoveryOutcome {
    CONVERGED,
    DEFERRED,
    SKIPPED
  }

  public record OrderReconcileResult(OrderRecord order, Integer nextCheckAfterSeconds) {}

  private record ClaimedOperation(
      long operationId,
      long orderId,
      String kind,
      String origin,
      String idempotencyKey,
      int attemptCount,
      LocalDateTime createdAt,
      long saleId,
      long buyerId,
      String orderNumber,
      String paymentKey,
      long amount) {}

  private record ReconcileOutcome(
      OrderRecord order, boolean converged, Integer nextCheckAfterSeconds) {}
}
