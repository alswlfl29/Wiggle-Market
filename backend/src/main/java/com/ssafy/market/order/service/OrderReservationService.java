package com.ssafy.market.order.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.order.domain.NewOrderReservation;
import com.ssafy.market.order.domain.OrderAllocationTotals;
import com.ssafy.market.order.domain.OrderReservation;
import com.ssafy.market.order.domain.OrderReservationState;
import com.ssafy.market.order.domain.ProductCheckSnapshot;
import com.ssafy.market.order.domain.ProductLockTarget;
import com.ssafy.market.order.domain.ReservationHeldTotals;
import com.ssafy.market.order.domain.SaleLockTarget;
import com.ssafy.market.order.domain.SaleMemberUsage;
import com.ssafy.market.order.dto.request.CreateOrderReservationRequest;
import com.ssafy.market.order.error.OrderErrorCode;
import com.ssafy.market.order.mapper.OrderReservationMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
public class OrderReservationService {

  private static final Logger log = LoggerFactory.getLogger(OrderReservationService.class);
  private static final long RESERVATION_TTL_MINUTES = 30L;
  private static final int MAX_LOCK_RETRY_ATTEMPTS = 3;

  private final OrderReservationMapper mapper;
  private final ProductRestrictionChecker productRestrictionChecker;
  private final TransactionOperations transactionOperations;
  private final Clock clock;

  public OrderReservationResult createReservation(
      long buyerId, CreateOrderReservationRequest request) {
    long saleId = parsePositiveId(request.saleId());
    int quantity = request.quantity();
    String clientRequestId = request.clientRequestId();

    Optional<OrderReservation> preExisting =
        mapper.findByBuyerIdAndClientRequestId(buyerId, clientRequestId);
    if (preExisting.isPresent()) {
      return resolveExisting(preExisting.get(), saleId, quantity);
    }

    Long productId =
        mapper
            .findProductIdBySaleId(saleId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    for (int attempt = 1; attempt <= MAX_LOCK_RETRY_ATTEMPTS; attempt++) {
      try {
        return transactionOperations.execute(
            status -> reserveAtomically(buyerId, saleId, productId, quantity, clientRequestId));
      } catch (DuplicateKeyException ex) {
        OrderReservation existing =
            mapper
                .findByBuyerIdAndClientRequestId(buyerId, clientRequestId)
                .orElseThrow(() -> new ApiException(CommonErrorCode.IDEMPOTENCY_CONFLICT));
        return resolveExisting(existing, saleId, quantity);
      } catch (PessimisticLockingFailureException ex) {
        Optional<OrderReservation> existingAfterRollback =
            mapper.findByBuyerIdAndClientRequestId(buyerId, clientRequestId);
        if (existingAfterRollback.isPresent()) {
          return resolveExisting(existingAfterRollback.get(), saleId, quantity);
        }
        if (attempt == MAX_LOCK_RETRY_ATTEMPTS) {
          throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
      }
    }
    throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
  }

  private OrderReservationResult reserveAtomically(
      long buyerId, long saleId, long productId, int quantity, String clientRequestId) {
    // Lock order: products -> sales -> sale_member_usage -> order_reservations -> orders
    ProductLockTarget product =
        mapper
            .lockProductWithCertificationPolicy(productId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    SaleLockTarget sale =
        mapper
            .lockSaleById(saleId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));

    mapper.insertSaleMemberUsageIfAbsent(saleId, buyerId);
    SaleMemberUsage usage =
        mapper
            .lockSaleMemberUsage(saleId, buyerId)
            .orElseThrow(() -> new ApiException(CommonErrorCode.INTERNAL_ERROR));

    Optional<OrderReservation> lockedExisting =
        mapper.findByBuyerIdAndClientRequestId(buyerId, clientRequestId);
    if (lockedExisting.isPresent()) {
      return resolveExisting(lockedExisting.get(), saleId, quantity);
    }

    List<ProductCheckSnapshot> checks = mapper.findProductChecks(productId);
    if (productRestrictionChecker.isRestricted(product, checks)) {
      throw new ApiException(OrderErrorCode.PRODUCT_RESTRICTED);
    }

    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now(clock).truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    if (!now.isBefore(sale.endsAt())) {
      throw new ApiException(OrderErrorCode.SALE_ENDED);
    }
    if (now.isBefore(sale.startsAt())) {
      throw new ApiException(OrderErrorCode.SALE_NOT_STARTED);
    }

    verifyAggregationConsistency(sale, usage);

    long projectedSaleAllocated = (long) sale.heldQuantity() + sale.soldQuantity() + quantity;
    if (projectedSaleAllocated > sale.supplyQuantity()) {
      throw new ApiException(OrderErrorCode.SOLD_OUT);
    }

    long projectedMemberAllocated = (long) usage.heldQuantity() + usage.paidQuantity() + quantity;
    if (projectedMemberAllocated > sale.perMemberLimit()) {
      throw new ApiException(OrderErrorCode.MEMBER_LIMIT_EXCEEDED);
    }

    LocalDateTime expiresAt = now.plusMinutes(RESERVATION_TTL_MINUTES);
    NewOrderReservation newReservation =
        new NewOrderReservation(buyerId, saleId, quantity, clientRequestId, now, expiresAt);
    mapper.insertReservation(newReservation);
    mapper.incrementSaleHeldQuantity(saleId, quantity);
    mapper.incrementMemberHeldQuantity(saleId, buyerId, quantity);

    OrderReservation created =
        new OrderReservation(
            newReservation.getId(),
            buyerId,
            saleId,
            quantity,
            clientRequestId,
            OrderReservationState.HELD,
            expiresAt,
            null,
            null,
            now,
            now);
    return new OrderReservationResult(created, true);
  }

  private void verifyAggregationConsistency(SaleLockTarget sale, SaleMemberUsage usage) {
    ReservationHeldTotals heldTotals = mapper.sumHeldReservations(sale.id(), usage.memberId());
    OrderAllocationTotals orderTotals =
        mapper.sumActiveOrderAllocations(sale.id(), usage.memberId());

    long expectedSaleHeld = heldTotals.saleHeldQuantity() + orderTotals.saleHeldQuantity();
    long expectedSaleSold = orderTotals.saleSoldQuantity();
    long expectedMemberHeld = heldTotals.memberHeldQuantity() + orderTotals.memberHeldQuantity();
    long expectedMemberPaid = orderTotals.memberSoldQuantity();

    if (sale.heldQuantity() != expectedSaleHeld
        || sale.soldQuantity() != expectedSaleSold
        || usage.heldQuantity() != expectedMemberHeld
        || usage.paidQuantity() != expectedMemberPaid) {
      log.error(
          "Inventory aggregation mismatch detected: saleId={}, saleHeld={}/{}, saleSold={}/{},"
              + " memberHeld={}/{}, memberPaid={}/{}",
          sale.id(),
          sale.heldQuantity(),
          expectedSaleHeld,
          sale.soldQuantity(),
          expectedSaleSold,
          usage.heldQuantity(),
          expectedMemberHeld,
          usage.paidQuantity(),
          expectedMemberPaid);
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR);
    }
  }

  private OrderReservationResult resolveExisting(
      OrderReservation existing, long saleId, int quantity) {
    if (existing.saleId() != saleId || existing.quantity() != quantity) {
      throw new ApiException(CommonErrorCode.IDEMPOTENCY_CONFLICT);
    }
    return new OrderReservationResult(existing, false);
  }

  private long parsePositiveId(String rawSaleId) {
    try {
      long parsed = Long.parseLong(rawSaleId);
      if (parsed <= 0) {
        throw invalidSaleId();
      }
      return parsed;
    } catch (NumberFormatException ex) {
      throw invalidSaleId();
    }
  }

  private ApiException invalidSaleId() {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        CommonErrorCode.INVALID_INPUT.defaultMessage(),
        List.of(new FieldErrorItem("sale_id", "INVALID_FORMAT", "양의 정수 판매 ID를 입력해 주세요.")));
  }
}
