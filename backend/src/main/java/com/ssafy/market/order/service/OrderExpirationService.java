package com.ssafy.market.order.service;

import com.ssafy.market.order.domain.OrderAllocationState;
import com.ssafy.market.order.domain.OrderAllocationTarget;
import com.ssafy.market.order.domain.OrderExpirationSummary;
import com.ssafy.market.order.domain.OrderExpirationTarget;
import com.ssafy.market.order.domain.OrderReservation;
import com.ssafy.market.order.domain.OrderReservationState;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.PaymentStatus;
import com.ssafy.market.order.mapper.OrderExpirationMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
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
public class OrderExpirationService {

  private static final Logger log = LoggerFactory.getLogger(OrderExpirationService.class);
  private static final int MAX_LOCK_RETRY_ATTEMPTS = 3;

  private final OrderExpirationMapper mapper;
  private final TransactionOperations transactionOperations;
  private final Clock clock;
  private final OrderExpirationProperties properties;

  public OrderExpirationSummary expireExpiredAllocations() {
    return expireExpiredAllocations(currentUtcNow(), properties.batchSize());
  }

  public OrderExpirationSummary expireExpiredAllocations(LocalDateTime nowUtc, int batchSize) {
    if (batchSize <= 0) {
      throw new IllegalArgumentException("batchSize must be positive");
    }
    LocalDateTime normalizedNow = nowUtc.truncatedTo(ChronoUnit.MICROS);

    int expiredReservations = 0;
    List<OrderAllocationTarget> reservationCandidates =
        mapper.findExpiredHeldReservations(normalizedNow, batchSize);
    for (OrderAllocationTarget candidate : reservationCandidates) {
      try {
        if (expireReservationTarget(candidate, normalizedNow)) {
          expiredReservations++;
        }
      } catch (RuntimeException ex) {
        log.error(
            "Failed to expire unused reservation: reservationId={}, saleId={}",
            candidate.id(),
            candidate.saleId(),
            ex);
      }
    }

    int expiredOrders = 0;
    List<OrderAllocationTarget> orderCandidates =
        mapper.findExpiredReadyOrders(normalizedNow, batchSize);
    for (OrderAllocationTarget candidate : orderCandidates) {
      try {
        if (expireOrderTarget(candidate, normalizedNow)) {
          expiredOrders++;
        }
      } catch (RuntimeException ex) {
        log.error(
            "Failed to expire READY order: orderId={}, saleId={}",
            candidate.id(),
            candidate.saleId(),
            ex);
      }
    }

    return new OrderExpirationSummary(expiredReservations, expiredOrders);
  }

  public boolean expireReservation(long reservationId) {
    return expireReservation(reservationId, currentUtcNow());
  }

  public boolean expireReservation(long reservationId, LocalDateTime nowUtc) {
    Optional<OrderAllocationTarget> target = mapper.findReservationTargetById(reservationId);
    if (target.isEmpty()) {
      return false;
    }
    return expireReservationTarget(target.get(), nowUtc.truncatedTo(ChronoUnit.MICROS));
  }

  public boolean expireOrder(long orderId) {
    return expireOrder(orderId, currentUtcNow());
  }

  public boolean expireOrder(long orderId, LocalDateTime nowUtc) {
    Optional<OrderAllocationTarget> target = mapper.findOrderTargetById(orderId);
    if (target.isEmpty()) {
      return false;
    }
    return expireOrderTarget(target.get(), nowUtc.truncatedTo(ChronoUnit.MICROS));
  }

  private boolean expireReservationTarget(OrderAllocationTarget target, LocalDateTime nowUtc) {
    return executeWithLockRetry(() ->
        Boolean.TRUE.equals(
            transactionOperations.execute(status -> expireReservationAtomically(target, nowUtc))));
  }

  private boolean expireOrderTarget(OrderAllocationTarget target, LocalDateTime nowUtc) {
    return executeWithLockRetry(() ->
        Boolean.TRUE.equals(
            transactionOperations.execute(status -> expireOrderAtomically(target, nowUtc))));
  }

  private boolean expireReservationAtomically(OrderAllocationTarget target, LocalDateTime nowUtc) {
    // Lock order: sales -> sale_member_usage -> order_reservations
    if (mapper.lockSaleById(target.saleId()).isEmpty()) {
      return false;
    }
    if (mapper.lockSaleMemberUsage(target.saleId(), target.buyerId()).isEmpty()) {
      return false;
    }
    Optional<OrderReservation> locked = mapper.lockReservationById(target.id());
    if (locked.isEmpty()) {
      return false;
    }

    OrderReservation reservation = locked.get();
    if (reservation.saleId() != target.saleId() || reservation.buyerId() != target.buyerId()) {
      return false;
    }
    if (reservation.state() != OrderReservationState.HELD) {
      return false;
    }
    if (nowUtc.isBefore(reservation.expiresAt())) {
      return false;
    }

    int released = mapper.releaseExpiredReservation(reservation.id(), nowUtc);
    if (released != 1) {
      return false;
    }

    int saleUpdated =
        mapper.decrementSaleHeldQuantity(reservation.saleId(), reservation.quantity());
    int memberUpdated =
        mapper.decrementMemberHeldQuantity(
            reservation.saleId(), reservation.buyerId(), reservation.quantity());
    if (saleUpdated != 1 || memberUpdated != 1) {
      throw new IllegalStateException(
          "Held quantity underflow while expiring reservation: reservationId="
              + reservation.id()
              + ", saleId="
              + reservation.saleId());
    }
    return true;
  }

  private boolean expireOrderAtomically(OrderAllocationTarget target, LocalDateTime nowUtc) {
    // Lock order: sales -> sale_member_usage -> orders -> payment_operations
    if (mapper.lockSaleById(target.saleId()).isEmpty()) {
      return false;
    }
    if (mapper.lockSaleMemberUsage(target.saleId(), target.buyerId()).isEmpty()) {
      return false;
    }
    Optional<OrderExpirationTarget> locked = mapper.lockOrderById(target.id());
    if (locked.isEmpty()) {
      return false;
    }

    OrderExpirationTarget order = locked.get();
    if (order.saleId() != target.saleId() || order.buyerId() != target.buyerId()) {
      return false;
    }
    if (order.status() != OrderStatus.PAYMENT_PENDING
        || order.paymentStatus() != PaymentStatus.READY
        || order.allocationState() != OrderAllocationState.HELD
        || order.paymentKey() != null) {
      return false;
    }
    if (nowUtc.isBefore(order.expiresAt())) {
      return false;
    }
    if (mapper.findAnyPaymentOperationId(order.id()).isPresent()) {
      return false;
    }

    int expired = mapper.expireReadyOrder(order.id(), nowUtc);
    if (expired != 1) {
      return false;
    }

    int saleUpdated = mapper.decrementSaleHeldQuantity(order.saleId(), order.quantity());
    int memberUpdated =
        mapper.decrementMemberHeldQuantity(order.saleId(), order.buyerId(), order.quantity());
    if (saleUpdated != 1 || memberUpdated != 1) {
      throw new IllegalStateException(
          "Held quantity underflow while expiring order: orderId="
              + order.id()
              + ", saleId="
              + order.saleId());
    }
    return true;
  }

  private boolean executeWithLockRetry(BooleanSupplier action) {
    for (int attempt = 1; attempt <= MAX_LOCK_RETRY_ATTEMPTS; attempt++) {
      try {
        return action.getAsBoolean();
      } catch (PessimisticLockingFailureException ex) {
        if (attempt == MAX_LOCK_RETRY_ATTEMPTS) {
          throw ex;
        }
      }
    }
    return false;
  }

  private LocalDateTime currentUtcNow() {
    return LocalDateTime.ofInstant(
        Instant.now(clock).truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
  }
}
