package com.ssafy.market.order.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.order.domain.NewPaymentOperation;
import com.ssafy.market.order.domain.OrderAllocationState;
import com.ssafy.market.order.domain.OrderRecord;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.PaymentOperationRecord;
import com.ssafy.market.order.domain.PaymentProvider;
import com.ssafy.market.order.domain.PaymentStatus;
import com.ssafy.market.order.dto.request.ConfirmPaymentRequest;
import com.ssafy.market.order.dto.request.PaymentInterruptionRequest;
import com.ssafy.market.order.dto.response.OrderResultResponse;
import com.ssafy.market.order.dto.response.PaymentSessionResponse;
import com.ssafy.market.order.error.OrderErrorCode;
import com.ssafy.market.order.external.TossConfirmCommand;
import com.ssafy.market.order.external.TossConfirmResult;
import com.ssafy.market.order.external.TossPaymentClient;
import com.ssafy.market.order.external.TossPaymentLookupCommand;
import com.ssafy.market.order.external.TossPaymentLookupOutcome;
import com.ssafy.market.order.external.TossPaymentLookupResult;
import com.ssafy.market.order.mapper.OrderMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.JsonNode;

@Service
@Profile("!bootstrap")
public class OrderPaymentService {

  private static final Logger log = LoggerFactory.getLogger(OrderPaymentService.class);

  private static final int MAX_LOCK_RETRY_ATTEMPTS = 3;
  private static final int DEFAULT_NEXT_CHECK_AFTER_SECONDS = 5;
  private static final int MAX_PROVIDER_ERROR_CODE_LENGTH = 100;
  private static final String CURRENCY_KRW = "KRW";
  private static final String OPERATION_KIND_APPROVE = "APPROVE";
  private static final String OPERATION_ORIGIN_BUYER = "BUYER";
  private static final String OPERATION_ORIGIN_SYSTEM_LATE_APPROVAL = "SYSTEM_LATE_APPROVAL";
  private static final String OPERATION_STATUS_IN_FLIGHT = "IN_FLIGHT";
  private static final String OPERATION_STATUS_SUCCEEDED = "SUCCEEDED";
  private static final String OPERATION_STATUS_FAILED = "FAILED";
  private static final String OPERATION_STATUS_UNKNOWN = "UNKNOWN";
  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final Pattern ASCII_PRINTABLE_NON_SPACE_PATTERN =
      Pattern.compile("^[\\x21-\\x7E]+$");

  private final OrderMapper orderMapper;
  private final OrderService orderService;
  private final OrderProductSnapshotBuilder snapshotBuilder;
  private final TossPaymentClient tossPaymentClient;
  private final TransactionOperations transactionOperations;
  private final Clock clock;
  private final PaymentOperationRecoveryService recoveryService;
  private final PaymentOperationRecoveryProperties recoveryProperties;

  @Autowired
  public OrderPaymentService(
      OrderMapper orderMapper,
      OrderService orderService,
      OrderProductSnapshotBuilder snapshotBuilder,
      TossPaymentClient tossPaymentClient,
      TransactionOperations transactionOperations,
      Clock clock,
      PaymentOperationRecoveryService recoveryService,
      PaymentOperationRecoveryProperties recoveryProperties) {
    this.orderMapper = orderMapper;
    this.orderService = orderService;
    this.snapshotBuilder = snapshotBuilder;
    this.tossPaymentClient = tossPaymentClient;
    this.transactionOperations = transactionOperations;
    this.clock = clock;
    this.recoveryService = recoveryService;
    this.recoveryProperties = recoveryProperties;
  }

  OrderPaymentService(
      OrderMapper orderMapper,
      OrderService orderService,
      OrderProductSnapshotBuilder snapshotBuilder,
      TossPaymentClient tossPaymentClient,
      TransactionOperations transactionOperations,
      Clock clock) {
    this(
        orderMapper,
        orderService,
        snapshotBuilder,
        tossPaymentClient,
        transactionOperations,
        clock,
        new PaymentOperationRecoveryService(
            orderMapper,
            tossPaymentClient,
            transactionOperations,
            PaymentOperationRecoveryProperties.defaults(),
            clock),
        PaymentOperationRecoveryProperties.defaults());
  }

  @Transactional(readOnly = true)
  public PaymentSessionResponse getPaymentSession(long buyerId, String rawOrderId) {
    long orderId = parsePositiveId(rawOrderId, "order_id");
    OrderRecord order =
        orderMapper
            .findByIdAndBuyerId(orderId, buyerId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    if (order.paymentProvider() != PaymentProvider.TOSS_TEST || order.totalAmount() <= 0L) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    List<String> activeKinds = orderMapper.findActivePaymentOperationKinds(order.id());
    if (order.paymentStatus() == PaymentStatus.APPROVING
        || order.paymentStatus() == PaymentStatus.APPROVAL_UNKNOWN
        || activeKinds.contains(OPERATION_KIND_APPROVE)) {
      throw new ApiException(OrderErrorCode.PAYMENT_IN_PROGRESS);
    }

    if (order.status() == OrderStatus.EXPIRED) {
      throw new ApiException(OrderErrorCode.ORDER_EXPIRED);
    }

    if (order.status() != OrderStatus.PAYMENT_PENDING
        || order.paymentStatus() != PaymentStatus.READY
        || order.allocationState() != OrderAllocationState.HELD) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    LocalDateTime nowUtc = currentUtcNow();
    if (!nowUtc.isBefore(order.expiresAt())) {
      throw new ApiException(OrderErrorCode.ORDER_EXPIRED);
    }

    JsonNode snapshotNode = snapshotBuilder.parseSnapshot(order.productSnapshotJson());
    String orderName = snapshotBuilder.extractProductName(snapshotNode);
    String orderIdString = String.valueOf(order.id());

    return new PaymentSessionResponse(
        orderIdString,
        order.orderNumber(),
        orderName,
        order.totalAmount(),
        CURRENCY_KRW,
        order.paymentProvider().name(),
        "/orders/" + orderIdString + "/payment/success",
        "/orders/" + orderIdString + "/payment/fail",
        formatUtc(order.expiresAt()));
  }

  public OrderPaymentResult confirmPayment(
      long buyerId, String rawOrderId, ConfirmPaymentRequest request) {
    long orderId = parsePositiveId(rawOrderId, "order_id");
    String orderNumber = normalizeOrderNumber(request.orderNumber());
    String paymentKey = normalizePaymentKey(request.paymentKey());
    long amount = request.amount();

    ApprovalStartDecision decision =
        startApprovalWithRetry(buyerId, orderId, orderNumber, paymentKey, amount);
    if (decision.existingResult() != null) {
      return decision.existingResult();
    }

    PendingApproval pending = decision.pendingApproval();
    TossConfirmResult confirmResult;
    try {
      confirmResult =
          tossPaymentClient.confirmPayment(
              new TossConfirmCommand(
                  pending.paymentKey(),
                  pending.orderNumber(),
                  pending.amount(),
                  pending.idempotencyKey()));
    } catch (RuntimeException ex) {
      log.warn(
          "Unexpected runtime error during Toss confirm: orderId={}, exception={}",
          pending.orderId(),
          ex.getClass().getSimpleName());
      confirmResult = TossConfirmResult.unknown("CLIENT_RUNTIME_ERROR");
    }

    return finalizeApprovalWithRetry(pending, confirmResult);
  }

  public OrderPaymentResult handlePaymentInterruption(
      long buyerId, String rawOrderId, PaymentInterruptionRequest request) {
    long orderId = parsePositiveId(rawOrderId, "order_id");
    String providerCode = normalizeOptionalProviderCode(request);

    OrderRecord order =
        orderMapper
            .findByIdAndBuyerId(orderId, buyerId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    if (order.paymentProvider() != PaymentProvider.TOSS_TEST
        || order.status() != OrderStatus.PAYMENT_PENDING) {
      return toPaymentResult(order);
    }

    Optional<Long> existingOpId = orderMapper.findAnyPaymentOperationId(order.id());
    if (order.paymentStatus() != PaymentStatus.READY
        || order.allocationState() != OrderAllocationState.HELD
        || order.paymentKey() != null
        || existingOpId.isPresent()) {
      // Approval already started or status is uncertain: never fail or release inventory.
      PaymentOperationRecord activeOp =
          orderMapper.findLatestActivePaymentOperation(order.id()).orElse(null);
      int nextCheckSeconds =
          recoveryService.computeNextCheckAfterSeconds(activeOp, currentUtcNow());
      log.info(
          "Payment interruption deferred because approval already started: orderId={}, providerCode={}",
          order.id(),
          providerCode);
      return toPaymentResult(order, nextCheckSeconds);
    }

    TossPaymentLookupResult lookupResult = callLookupSafely(order);
    if (lookupResult.outcome() == TossPaymentLookupOutcome.UNKNOWN) {
      log.info(
          "Payment interruption kept HELD because external lookup was uncertain: orderId={}, providerCode={}, lookupError={}",
          order.id(),
          providerCode,
          lookupResult.providerErrorCode());
      return new OrderPaymentResult(
          orderService.buildCheckRequiredResultResponse(
              order, recoveryProperties.baseCheckDelaySeconds()),
          true);
    }

    return finalizeInterruptionWithRetry(buyerId, order, lookupResult);
  }

  public OrderPaymentResult recheckPaymentResult(long buyerId, String rawOrderId) {
    long orderId = parsePositiveId(rawOrderId, "order_id");
    OrderRecord order =
        orderMapper
            .findByIdAndBuyerId(orderId, buyerId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    if (order.paymentProvider() != PaymentProvider.TOSS_TEST) {
      return toPaymentResult(order);
    }

    List<String> activeKinds = orderMapper.findActivePaymentOperationKinds(order.id());
    boolean requiresCheck =
        order.paymentStatus() == PaymentStatus.APPROVING
            || order.paymentStatus() == PaymentStatus.APPROVAL_UNKNOWN
            || order.paymentStatus() == PaymentStatus.CANCELLING
            || order.paymentStatus() == PaymentStatus.CANCEL_UNKNOWN
            || !activeKinds.isEmpty();

    if (!requiresCheck) {
      return toPaymentResult(order);
    }

    PaymentOperationRecoveryService.OrderReconcileResult reconciled =
        recoveryService.reconcileActiveOperationForOrder(order.id());
    return toPaymentResult(reconciled.order(), reconciled.nextCheckAfterSeconds());
  }

  private ApprovalStartDecision startApprovalWithRetry(
      long buyerId, long orderId, String orderNumber, String paymentKey, long amount) {
    for (int attempt = 1; attempt <= MAX_LOCK_RETRY_ATTEMPTS; attempt++) {
      try {
        return Objects.requireNonNull(
            transactionOperations.execute(status ->
                startApprovalAtomically(buyerId, orderId, orderNumber, paymentKey, amount)));
      } catch (DuplicateKeyException ex) {
        // Either the same payment_key was already bound to another order (uq_orders_3)
        // or a concurrent approval raced on active_guard. Re-check current order state.
        OrderRecord existing =
            orderMapper
                .findByIdAndBuyerId(orderId, buyerId)
                .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
        if (existing.paymentKey() != null && existing.paymentKey().equals(paymentKey)) {
          return ApprovalStartDecision.existing(toPaymentResult(existing));
        }
        throw new ApiException(OrderErrorCode.PAYMENT_KEY_MISMATCH);
      } catch (PessimisticLockingFailureException ex) {
        if (attempt == MAX_LOCK_RETRY_ATTEMPTS) {
          throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
      }
    }
    throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
  }

  private ApprovalStartDecision startApprovalAtomically(
      long buyerId, long orderId, String orderNumber, String paymentKey, long amount) {
    OrderRecord order =
        orderMapper
            .lockOrderByIdAndBuyerId(orderId, buyerId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    if (order.paymentProvider() != PaymentProvider.TOSS_TEST || order.totalAmount() <= 0L) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    if (!order.orderNumber().equals(orderNumber)) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    if (order.totalAmount() != amount) {
      throw new ApiException(OrderErrorCode.PAYMENT_AMOUNT_MISMATCH);
    }

    if (order.paymentKey() != null) {
      if (!order.paymentKey().equals(paymentKey)) {
        throw new ApiException(OrderErrorCode.PAYMENT_KEY_MISMATCH);
      }
      return ApprovalStartDecision.existing(toPaymentResult(order));
    }

    if (order.status() == OrderStatus.EXPIRED) {
      throw new ApiException(OrderErrorCode.ORDER_EXPIRED);
    }

    if (order.status() != OrderStatus.PAYMENT_PENDING
        || order.paymentStatus() != PaymentStatus.READY
        || order.allocationState() != OrderAllocationState.HELD) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    LocalDateTime nowUtc = currentUtcNow();
    if (!nowUtc.isBefore(order.expiresAt())) {
      throw new ApiException(OrderErrorCode.ORDER_EXPIRED);
    }

    List<String> activeKinds = orderMapper.findActivePaymentOperationKinds(order.id());
    if (activeKinds.contains(OPERATION_KIND_APPROVE)) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    int updated = orderMapper.startOrderApproval(order.id(), paymentKey, nowUtc);
    if (updated != 1) {
      throw new ApiException(CommonErrorCode.STATE_CONFLICT);
    }

    String requestId = UUID.randomUUID().toString();
    String idempotencyKey = "approve-" + order.id() + "-" + requestId;
    NewPaymentOperation operation =
        new NewPaymentOperation(
            order.id(),
            OPERATION_KIND_APPROVE,
            OPERATION_ORIGIN_BUYER,
            requestId,
            idempotencyKey,
            OPERATION_STATUS_IN_FLIGHT,
            1,
            nowUtc.plusSeconds(DEFAULT_NEXT_CHECK_AFTER_SECONDS),
            nowUtc.plusSeconds(recoveryProperties.leaseSeconds()),
            nowUtc);
    orderMapper.insertPaymentOperation(operation);

    return ApprovalStartDecision.proceed(
        new PendingApproval(
            order.id(),
            order.saleId(),
            order.buyerId(),
            order.orderNumber(),
            paymentKey,
            order.totalAmount(),
            operation.getId(),
            idempotencyKey));
  }

  private OrderPaymentResult finalizeApprovalWithRetry(
      PendingApproval pending, TossConfirmResult confirmResult) {
    for (int attempt = 1; attempt <= MAX_LOCK_RETRY_ATTEMPTS; attempt++) {
      try {
        return Objects.requireNonNull(
            transactionOperations.execute(
                status -> finalizeApprovalAtomically(pending, confirmResult)));
      } catch (PessimisticLockingFailureException ex) {
        if (attempt == MAX_LOCK_RETRY_ATTEMPTS) {
          throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
      }
    }
    throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
  }

  private OrderPaymentResult finalizeApprovalAtomically(
      PendingApproval pending, TossConfirmResult confirmResult) {
    // Lock order: sales -> sale_member_usage -> orders -> payment_operations
    orderMapper
        .lockSaleById(pending.saleId())
        .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    orderMapper
        .lockSaleMemberUsage(pending.saleId(), pending.buyerId())
        .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    OrderRecord order =
        orderMapper
            .lockOrderByIdAndBuyerId(pending.orderId(), pending.buyerId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    PaymentOperationRecord operation =
        orderMapper
            .lockPaymentOperationById(pending.operationId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    if (order.status() != OrderStatus.PAYMENT_PENDING
        || order.paymentStatus() != PaymentStatus.APPROVING
        || order.allocationState() != OrderAllocationState.HELD
        || isTerminalOperationStatus(operation.status())) {
      return toPaymentResult(order);
    }

    LocalDateTime nowUtc = currentUtcNow();
    LocalDateTime effectiveUpdatedAt =
        nowUtc.isBefore(operation.createdAt()) ? operation.createdAt() : nowUtc;
    String errorCode = truncateErrorCode(confirmResult.providerErrorCode());

    switch (confirmResult.outcome()) {
      case APPROVED -> {
        LocalDateTime paidAt =
            resolvePaidAt(confirmResult.approvedAtUtc(), order.createdAt(), effectiveUpdatedAt);
        if (!paidAt.isBefore(order.expiresAt())) {
          int orderUpdated =
              orderMapper.markOrderLateApprovalCancelling(
                  order.id(), order.paymentKey(), paidAt, effectiveUpdatedAt);
          int opUpdated =
              orderMapper.updatePaymentOperationOutcome(
                  operation.id(),
                  OPERATION_STATUS_SUCCEEDED,
                  null,
                  null,
                  effectiveUpdatedAt,
                  effectiveUpdatedAt);
          if (orderUpdated != 1 || opUpdated != 1) {
            throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
          }
          recoveryService.ensureSystemLateApprovalCancelOperation(order.id(), effectiveUpdatedAt);
        } else {
          int orderUpdated =
              orderMapper.completeOrderApproval(order.id(), paidAt, effectiveUpdatedAt);
          int saleUpdated = orderMapper.moveSaleHeldToSold(order.saleId(), order.quantity());
          int memberUpdated =
              orderMapper.moveMemberHeldToPaid(order.saleId(), order.buyerId(), order.quantity());
          int opUpdated =
              orderMapper.updatePaymentOperationOutcome(
                  operation.id(),
                  OPERATION_STATUS_SUCCEEDED,
                  null,
                  null,
                  effectiveUpdatedAt,
                  effectiveUpdatedAt);
          if (orderUpdated != 1 || saleUpdated != 1 || memberUpdated != 1 || opUpdated != 1) {
            throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
          }
        }
      }
      case REJECTED -> {
        int orderUpdated = orderMapper.failOrderApproval(order.id(), effectiveUpdatedAt);
        int saleUpdated = orderMapper.decrementSaleHeldQuantity(order.saleId(), order.quantity());
        int memberUpdated =
            orderMapper.decrementMemberHeldQuantity(
                order.saleId(), order.buyerId(), order.quantity());
        int opUpdated =
            orderMapper.updatePaymentOperationOutcome(
                operation.id(),
                OPERATION_STATUS_FAILED,
                errorCode,
                null,
                effectiveUpdatedAt,
                effectiveUpdatedAt);
        if (orderUpdated != 1 || saleUpdated != 1 || memberUpdated != 1 || opUpdated != 1) {
          throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
        }
      }
      case UNKNOWN -> {
        int orderUpdated = orderMapper.markOrderApprovalUnknown(order.id(), effectiveUpdatedAt);
        int opUpdated =
            orderMapper.updatePaymentOperationOutcome(
                operation.id(),
                OPERATION_STATUS_UNKNOWN,
                errorCode,
                effectiveUpdatedAt.plusSeconds(DEFAULT_NEXT_CHECK_AFTER_SECONDS),
                null,
                effectiveUpdatedAt);
        if (orderUpdated != 1 || opUpdated != 1) {
          throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
        }
      }
    }

    OrderRecord refreshed =
        orderMapper
            .findByIdAndBuyerId(order.id(), order.buyerId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    return toPaymentResult(refreshed);
  }

  private TossPaymentLookupResult callLookupSafely(OrderRecord order) {
    try {
      return tossPaymentClient.lookupPayment(
          new TossPaymentLookupCommand(
              order.paymentKey(), order.orderNumber(), order.totalAmount()));
    } catch (RuntimeException ex) {
      log.warn(
          "Unexpected runtime error during Toss lookup for interruption: orderId={}, exception={}",
          order.id(),
          ex.getClass().getSimpleName());
      return TossPaymentLookupResult.unknown("CLIENT_RUNTIME_ERROR");
    }
  }

  private OrderPaymentResult finalizeInterruptionWithRetry(
      long buyerId, OrderRecord initialOrder, TossPaymentLookupResult lookupResult) {
    for (int attempt = 1; attempt <= MAX_LOCK_RETRY_ATTEMPTS; attempt++) {
      try {
        return Objects.requireNonNull(
            transactionOperations.execute(
                status -> finalizeInterruptionAtomically(buyerId, initialOrder, lookupResult)));
      } catch (PessimisticLockingFailureException ex) {
        if (attempt == MAX_LOCK_RETRY_ATTEMPTS) {
          throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
      }
    }
    throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
  }

  private OrderPaymentResult finalizeInterruptionAtomically(
      long buyerId, OrderRecord initialOrder, TossPaymentLookupResult lookupResult) {
    // Lock order: sales -> sale_member_usage -> orders
    orderMapper
        .lockSaleById(initialOrder.saleId())
        .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    orderMapper
        .lockSaleMemberUsage(initialOrder.saleId(), buyerId)
        .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    OrderRecord order =
        orderMapper
            .lockOrderByIdAndBuyerId(initialOrder.id(), buyerId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    if (order.status() != OrderStatus.PAYMENT_PENDING
        || order.paymentStatus() != PaymentStatus.READY
        || order.allocationState() != OrderAllocationState.HELD
        || order.paymentKey() != null
        || orderMapper.findAnyPaymentOperationId(order.id()).isPresent()) {
      return toPaymentResult(order);
    }

    LocalDateTime nowUtc = currentUtcNow();
    LocalDateTime effectiveUpdatedAt =
        nowUtc.isBefore(order.createdAt()) ? order.createdAt() : nowUtc;

    switch (lookupResult.outcome()) {
      case NOT_APPROVED -> {
        int orderUpdated =
            !effectiveUpdatedAt.isBefore(order.expiresAt())
                ? orderMapper.expireReadyOrderOnInterruption(order.id(), effectiveUpdatedAt)
                : orderMapper.failReadyOrderOnInterruption(order.id(), effectiveUpdatedAt);
        int saleUpdated = orderMapper.decrementSaleHeldQuantity(order.saleId(), order.quantity());
        int memberUpdated =
            orderMapper.decrementMemberHeldQuantity(
                order.saleId(), order.buyerId(), order.quantity());
        if (orderUpdated != 1 || saleUpdated != 1 || memberUpdated != 1) {
          throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
        }
      }
      case APPROVED -> {
        LocalDateTime paidAt =
            resolvePaidAt(lookupResult.approvedAtUtc(), order.createdAt(), effectiveUpdatedAt);
        String resolvedPaymentKey = lookupResult.paymentKey();
        if (resolvedPaymentKey == null || resolvedPaymentKey.isBlank()) {
          return new OrderPaymentResult(
              orderService.buildCheckRequiredResultResponse(
                  order, recoveryProperties.baseCheckDelaySeconds()),
              true);
        }
        if (!paidAt.isBefore(order.expiresAt())) {
          int orderUpdated =
              orderMapper.markOrderLateApprovalCancelling(
                  order.id(), resolvedPaymentKey, paidAt, effectiveUpdatedAt);
          if (orderUpdated != 1) {
            throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
          }
          recoveryService.ensureSystemLateApprovalCancelOperation(order.id(), effectiveUpdatedAt);
        } else {
          int orderUpdated =
              orderMapper.completeOrderApprovalFromReady(
                  order.id(), resolvedPaymentKey, paidAt, effectiveUpdatedAt);
          int saleUpdated = orderMapper.moveSaleHeldToSold(order.saleId(), order.quantity());
          int memberUpdated =
              orderMapper.moveMemberHeldToPaid(order.saleId(), order.buyerId(), order.quantity());
          if (orderUpdated != 1 || saleUpdated != 1 || memberUpdated != 1) {
            throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
          }
        }
      }
      case CANCELLED -> {
        LocalDateTime paidAt =
            resolvePaidAt(lookupResult.approvedAtUtc(), order.createdAt(), effectiveUpdatedAt);
        LocalDateTime cancelledAt =
            resolveCancelledAt(lookupResult.cancelledAtUtc(), paidAt, effectiveUpdatedAt);
        int orderUpdated =
            orderMapper.completeOrderCancellation(
                order.id(),
                lookupResult.paymentKey(),
                paidAt,
                cancelledAt,
                OPERATION_ORIGIN_SYSTEM_LATE_APPROVAL,
                effectiveUpdatedAt);
        if (orderUpdated != 1) {
          throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
        }
        recoveryService.releaseOrderAllocationOnce(order);
      }
      case UNKNOWN -> {
        return new OrderPaymentResult(
            orderService.buildCheckRequiredResultResponse(
                order, recoveryProperties.baseCheckDelaySeconds()),
            true);
      }
    }

    OrderRecord refreshed =
        orderMapper
            .findByIdAndBuyerId(order.id(), order.buyerId())
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));
    return toPaymentResult(refreshed);
  }

  private OrderPaymentResult toPaymentResult(OrderRecord order) {
    return toPaymentResult(order, null);
  }

  private OrderPaymentResult toPaymentResult(
      OrderRecord order, Integer nextCheckAfterSecondsOverride) {
    OrderResultResponse response =
        orderService.buildOrderResultResponse(order, nextCheckAfterSecondsOverride);
    boolean pending = "CHECK_REQUIRED".equals(response.result());
    return new OrderPaymentResult(response, pending);
  }

  private static LocalDateTime resolveCancelledAt(
      LocalDateTime providerCancelledAt, LocalDateTime paidAt, LocalDateTime fallbackNow) {
    LocalDateTime candidate = providerCancelledAt != null ? providerCancelledAt : fallbackNow;
    if (candidate.isBefore(paidAt)) {
      return fallbackNow.isBefore(paidAt) ? paidAt : fallbackNow;
    }
    return candidate;
  }

  private static String normalizeOptionalProviderCode(PaymentInterruptionRequest request) {
    if (request == null || request.providerCode() == null) {
      return null;
    }
    String trimmed = request.providerCode().trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    if (trimmed.length() > MAX_PROVIDER_ERROR_CODE_LENGTH) {
      throw invalidField("provider_code", "INVALID_LENGTH", "결제사 오류 코드는 100자 이하로 입력해 주세요.");
    }
    return trimmed;
  }

  private LocalDateTime currentUtcNow() {
    return LocalDateTime.ofInstant(
        Instant.now(clock).truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
  }

  private static LocalDateTime resolvePaidAt(
      LocalDateTime providerApprovedAt, LocalDateTime orderCreatedAt, LocalDateTime fallbackNow) {
    LocalDateTime candidate = providerApprovedAt != null ? providerApprovedAt : fallbackNow;
    if (candidate.isBefore(orderCreatedAt)) {
      return fallbackNow.isBefore(orderCreatedAt) ? orderCreatedAt : fallbackNow;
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

  private static String formatUtc(LocalDateTime dateTime) {
    return dateTime == null ? null : ServerTime.format(dateTime.toInstant(ZoneOffset.UTC));
  }

  private static long parsePositiveId(String rawId, String fieldName) {
    if (rawId == null || !POSITIVE_ID_PATTERN.matcher(rawId).matches()) {
      throw invalidField(fieldName, "INVALID_FORMAT", "양의 정수 식별자를 입력해 주세요.");
    }
    try {
      long parsed = Long.parseLong(rawId);
      if (parsed <= 0) {
        throw invalidField(fieldName, "INVALID_FORMAT", "양의 정수 식별자를 입력해 주세요.");
      }
      return parsed;
    } catch (NumberFormatException ex) {
      throw invalidField(fieldName, "INVALID_FORMAT", "양의 정수 식별자를 입력해 주세요.");
    }
  }

  private static String normalizeOrderNumber(String rawOrderNumber) {
    String trimmed = rawOrderNumber == null ? "" : rawOrderNumber.trim();
    if (trimmed.isEmpty()
        || trimmed.length() > 64
        || !ASCII_PRINTABLE_NON_SPACE_PATTERN.matcher(trimmed).matches()) {
      throw invalidField("order_number", "INVALID_FORMAT", "올바른 주문 번호 형식이 아닙니다.");
    }
    return trimmed;
  }

  private static String normalizePaymentKey(String rawPaymentKey) {
    String trimmed = rawPaymentKey == null ? "" : rawPaymentKey.trim();
    if (trimmed.isEmpty()
        || trimmed.length() > 512
        || !ASCII_PRINTABLE_NON_SPACE_PATTERN.matcher(trimmed).matches()) {
      throw invalidField("payment_key", "INVALID_FORMAT", "올바른 결제 키 형식이 아닙니다.");
    }
    return trimmed;
  }

  private static ApiException invalidField(String field, String code, String message) {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        CommonErrorCode.INVALID_INPUT.defaultMessage(),
        List.of(new FieldErrorItem(field, code, message)));
  }

  private record PendingApproval(
      long orderId,
      long saleId,
      long buyerId,
      String orderNumber,
      String paymentKey,
      long amount,
      long operationId,
      String idempotencyKey) {

    @Override
    public String toString() {
      return "PendingApproval{orderId="
          + orderId
          + ", saleId="
          + saleId
          + ", orderNumber='"
          + orderNumber
          + "', amount="
          + amount
          + ", operationId="
          + operationId
          + "}";
    }
  }

  private record ApprovalStartDecision(
      OrderPaymentResult existingResult, PendingApproval pendingApproval) {

    private static ApprovalStartDecision existing(OrderPaymentResult result) {
      return new ApprovalStartDecision(result, null);
    }

    private static ApprovalStartDecision proceed(PendingApproval pending) {
      return new ApprovalStartDecision(null, pending);
    }
  }
}
