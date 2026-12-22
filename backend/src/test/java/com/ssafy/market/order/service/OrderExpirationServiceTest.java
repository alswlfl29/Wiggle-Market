package com.ssafy.market.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
class OrderExpirationServiceTest {

  private static final Instant FIXED_INSTANT = Instant.parse("2026-12-22T01:30:00Z");
  private static final LocalDateTime NOW_UTC =
      LocalDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);

  @Mock private OrderExpirationMapper mapper;

  private OrderExpirationService service;

  @BeforeEach
  void setUp() {
    service =
        new OrderExpirationService(
            mapper,
            TransactionOperations.withoutTransaction(),
            Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC),
            OrderExpirationProperties.defaults());
  }

  @Test
  void expiresUnusedHeldReservationOnceInCanonicalLockOrder() {
    OrderAllocationTarget target = new OrderAllocationTarget(101L, 10L, 20L);
    OrderReservation reservation =
        new OrderReservation(
            101L,
            20L,
            10L,
            3,
            "11111111-1111-1111-1111-111111111111",
            OrderReservationState.HELD,
            NOW_UTC,
            null,
            null,
            NOW_UTC.minusMinutes(30),
            NOW_UTC.minusMinutes(30));

    when(mapper.findReservationTargetById(101L)).thenReturn(Optional.of(target));
    when(mapper.lockSaleById(10L)).thenReturn(Optional.of(10L));
    when(mapper.lockSaleMemberUsage(10L, 20L)).thenReturn(Optional.of(3));
    when(mapper.lockReservationById(101L)).thenReturn(Optional.of(reservation));
    when(mapper.releaseExpiredReservation(101L, NOW_UTC)).thenReturn(1);
    when(mapper.decrementSaleHeldQuantity(10L, 3)).thenReturn(1);
    when(mapper.decrementMemberHeldQuantity(10L, 20L, 3)).thenReturn(1);

    boolean expired = service.expireReservation(101L);

    assertThat(expired).isTrue();
    InOrder order = inOrder(mapper);
    order.verify(mapper).lockSaleById(10L);
    order.verify(mapper).lockSaleMemberUsage(10L, 20L);
    order.verify(mapper).lockReservationById(101L);
    order.verify(mapper).releaseExpiredReservation(101L, NOW_UTC);
    order.verify(mapper).decrementSaleHeldQuantity(10L, 3);
    order.verify(mapper).decrementMemberHeldQuantity(10L, 20L, 3);
  }

  @Test
  void doesNotExpireUnexpiredHeldReservation() {
    OrderAllocationTarget target = new OrderAllocationTarget(102L, 10L, 20L);
    OrderReservation reservation =
        new OrderReservation(
            102L,
            20L,
            10L,
            2,
            "22222222-2222-2222-2222-222222222222",
            OrderReservationState.HELD,
            NOW_UTC.plusSeconds(1),
            null,
            null,
            NOW_UTC.minusMinutes(30).plusSeconds(1),
            NOW_UTC.minusMinutes(30).plusSeconds(1));

    when(mapper.findReservationTargetById(102L)).thenReturn(Optional.of(target));
    when(mapper.lockSaleById(10L)).thenReturn(Optional.of(10L));
    when(mapper.lockSaleMemberUsage(10L, 20L)).thenReturn(Optional.of(2));
    when(mapper.lockReservationById(102L)).thenReturn(Optional.of(reservation));

    assertThat(service.expireReservation(102L)).isFalse();
    verify(mapper, never()).releaseExpiredReservation(anyLong(), any());
    verify(mapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
    verify(mapper, never()).decrementMemberHeldQuantity(anyLong(), anyLong(), anyInt());
  }

  @Test
  void doesNotReleaseConsumedOrAlreadyReleasedReservation() {
    OrderAllocationTarget target = new OrderAllocationTarget(103L, 10L, 20L);
    OrderReservation consumed =
        new OrderReservation(
            103L,
            20L,
            10L,
            2,
            "33333333-3333-3333-3333-333333333333",
            OrderReservationState.CONSUMED,
            NOW_UTC.minusMinutes(1),
            NOW_UTC.minusMinutes(20),
            null,
            NOW_UTC.minusMinutes(31),
            NOW_UTC.minusMinutes(20));

    when(mapper.findReservationTargetById(103L)).thenReturn(Optional.of(target));
    when(mapper.lockSaleById(10L)).thenReturn(Optional.of(10L));
    when(mapper.lockSaleMemberUsage(10L, 20L)).thenReturn(Optional.of(2));
    when(mapper.lockReservationById(103L)).thenReturn(Optional.of(consumed));

    assertThat(service.expireReservation(103L)).isFalse();
    verify(mapper, never()).releaseExpiredReservation(anyLong(), any());
    verify(mapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
  }

  @Test
  void expiresReadyOrderOnceInCanonicalLockOrder() {
    OrderAllocationTarget target = new OrderAllocationTarget(201L, 10L, 20L);
    OrderExpirationTarget orderTarget =
        new OrderExpirationTarget(
            201L,
            10L,
            20L,
            2,
            OrderStatus.PAYMENT_PENDING,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            null,
            NOW_UTC);

    when(mapper.findOrderTargetById(201L)).thenReturn(Optional.of(target));
    when(mapper.lockSaleById(10L)).thenReturn(Optional.of(10L));
    when(mapper.lockSaleMemberUsage(10L, 20L)).thenReturn(Optional.of(2));
    when(mapper.lockOrderById(201L)).thenReturn(Optional.of(orderTarget));
    when(mapper.findAnyPaymentOperationId(201L)).thenReturn(Optional.empty());
    when(mapper.expireReadyOrder(201L, NOW_UTC)).thenReturn(1);
    when(mapper.decrementSaleHeldQuantity(10L, 2)).thenReturn(1);
    when(mapper.decrementMemberHeldQuantity(10L, 20L, 2)).thenReturn(1);

    assertThat(service.expireOrder(201L)).isTrue();
    InOrder order = inOrder(mapper);
    order.verify(mapper).lockSaleById(10L);
    order.verify(mapper).lockSaleMemberUsage(10L, 20L);
    order.verify(mapper).lockOrderById(201L);
    order.verify(mapper).findAnyPaymentOperationId(201L);
    order.verify(mapper).expireReadyOrder(201L, NOW_UTC);
    order.verify(mapper).decrementSaleHeldQuantity(10L, 2);
    order.verify(mapper).decrementMemberHeldQuantity(10L, 20L, 2);
  }

  @Test
  void doesNotExpireApprovingOrApprovalUnknownOrderEvenAfterExpiration() {
    for (PaymentStatus status : List.of(PaymentStatus.APPROVING, PaymentStatus.APPROVAL_UNKNOWN)) {
      OrderAllocationTarget target = new OrderAllocationTarget(202L, 10L, 20L);
      OrderExpirationTarget orderTarget =
          new OrderExpirationTarget(
              202L,
              10L,
              20L,
              2,
              OrderStatus.PAYMENT_PENDING,
              status,
              OrderAllocationState.HELD,
              "pay-key-1",
              NOW_UTC.minusMinutes(10));

      when(mapper.findOrderTargetById(202L)).thenReturn(Optional.of(target));
      when(mapper.lockSaleById(10L)).thenReturn(Optional.of(10L));
      when(mapper.lockSaleMemberUsage(10L, 20L)).thenReturn(Optional.of(2));
      when(mapper.lockOrderById(202L)).thenReturn(Optional.of(orderTarget));

      assertThat(service.expireOrder(202L)).isFalse();
    }
    verify(mapper, never()).expireReadyOrder(anyLong(), any());
    verify(mapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
  }

  @Test
  void doesNotExpireReadyOrderWhenPaymentOperationAlreadyExists() {
    OrderAllocationTarget target = new OrderAllocationTarget(203L, 10L, 20L);
    OrderExpirationTarget orderTarget =
        new OrderExpirationTarget(
            203L,
            10L,
            20L,
            1,
            OrderStatus.PAYMENT_PENDING,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            null,
            NOW_UTC.minusMinutes(1));

    when(mapper.findOrderTargetById(203L)).thenReturn(Optional.of(target));
    when(mapper.lockSaleById(10L)).thenReturn(Optional.of(10L));
    when(mapper.lockSaleMemberUsage(10L, 20L)).thenReturn(Optional.of(1));
    when(mapper.lockOrderById(203L)).thenReturn(Optional.of(orderTarget));
    when(mapper.findAnyPaymentOperationId(203L)).thenReturn(Optional.of(999L));

    assertThat(service.expireOrder(203L)).isFalse();
    verify(mapper, never()).expireReadyOrder(anyLong(), any());
    verify(mapper, never()).decrementSaleHeldQuantity(anyLong(), anyInt());
  }

  @Test
  void throwsOnHeldQuantityUnderflowToRollBackTransaction() {
    OrderAllocationTarget target = new OrderAllocationTarget(204L, 10L, 20L);
    OrderExpirationTarget orderTarget =
        new OrderExpirationTarget(
            204L,
            10L,
            20L,
            2,
            OrderStatus.PAYMENT_PENDING,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            null,
            NOW_UTC.minusMinutes(1));

    when(mapper.findOrderTargetById(204L)).thenReturn(Optional.of(target));
    when(mapper.lockSaleById(10L)).thenReturn(Optional.of(10L));
    when(mapper.lockSaleMemberUsage(10L, 20L)).thenReturn(Optional.of(2));
    when(mapper.lockOrderById(204L)).thenReturn(Optional.of(orderTarget));
    when(mapper.findAnyPaymentOperationId(204L)).thenReturn(Optional.empty());
    when(mapper.expireReadyOrder(204L, NOW_UTC)).thenReturn(1);
    when(mapper.decrementSaleHeldQuantity(10L, 2)).thenReturn(0);

    assertThatThrownBy(() -> service.expireOrder(204L)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void sweepsBothReservationsAndOrdersAndRetriesTransientLockFailure() {
    OrderAllocationTarget rsvTarget = new OrderAllocationTarget(301L, 10L, 20L);
    OrderAllocationTarget orderTarget = new OrderAllocationTarget(401L, 10L, 21L);
    OrderReservation reservation =
        new OrderReservation(
            301L,
            20L,
            10L,
            1,
            "44444444-4444-4444-4444-444444444444",
            OrderReservationState.HELD,
            NOW_UTC.minusMinutes(1),
            null,
            null,
            NOW_UTC.minusMinutes(31),
            NOW_UTC.minusMinutes(31));
    OrderExpirationTarget order =
        new OrderExpirationTarget(
            401L,
            10L,
            21L,
            2,
            OrderStatus.PAYMENT_PENDING,
            PaymentStatus.READY,
            OrderAllocationState.HELD,
            null,
            NOW_UTC.minusMinutes(2));

    when(mapper.findExpiredHeldReservations(NOW_UTC, 100)).thenReturn(List.of(rsvTarget));
    when(mapper.findExpiredReadyOrders(NOW_UTC, 100)).thenReturn(List.of(orderTarget));

    when(mapper.lockSaleById(10L))
        .thenThrow(new CannotAcquireLockException("transient"))
        .thenReturn(Optional.of(10L))
        .thenReturn(Optional.of(10L));
    when(mapper.lockSaleMemberUsage(10L, 20L)).thenReturn(Optional.of(1));
    when(mapper.lockReservationById(301L)).thenReturn(Optional.of(reservation));
    when(mapper.releaseExpiredReservation(301L, NOW_UTC)).thenReturn(1);
    when(mapper.decrementSaleHeldQuantity(10L, 1)).thenReturn(1);
    when(mapper.decrementMemberHeldQuantity(10L, 20L, 1)).thenReturn(1);

    when(mapper.lockSaleMemberUsage(10L, 21L)).thenReturn(Optional.of(2));
    when(mapper.lockOrderById(401L)).thenReturn(Optional.of(order));
    when(mapper.findAnyPaymentOperationId(401L)).thenReturn(Optional.empty());
    when(mapper.expireReadyOrder(401L, NOW_UTC)).thenReturn(1);
    when(mapper.decrementSaleHeldQuantity(10L, 2)).thenReturn(1);
    when(mapper.decrementMemberHeldQuantity(10L, 21L, 2)).thenReturn(1);

    OrderExpirationSummary summary = service.expireExpiredAllocations();

    assertThat(summary).isEqualTo(new OrderExpirationSummary(1, 1));
    verify(mapper, times(3)).lockSaleById(10L);
  }
}
