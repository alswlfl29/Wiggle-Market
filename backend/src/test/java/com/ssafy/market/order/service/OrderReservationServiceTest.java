package com.ssafy.market.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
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
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionOperations;

class OrderReservationServiceTest {

  private static final Instant FIXED_NOW = Instant.parse("2026-12-21T06:00:00.123456Z");
  private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(FIXED_NOW, ZoneOffset.UTC);
  private static final long BUYER_ID = 7L;
  private static final long SALE_ID = 801L;
  private static final long PRODUCT_ID = 501L;
  private static final String UUID_1 = "4dce1d94-7c2f-4d4f-9986-520a62509a2e";

  private OrderReservationMapper mapper;
  private OrderReservationService service;

  @BeforeEach
  void setUp() {
    mapper = mock(OrderReservationMapper.class);
    service =
        new OrderReservationService(
            mapper,
            new ProductRestrictionChecker(),
            TransactionOperations.withoutTransaction(),
            Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
  }

  @Test
  void createsReservationFollowingLockOrderAndIncrementsHeldAggregates() {
    stubValidSaleEnvironment(
        new SaleLockTarget(
            SALE_ID, 20L, PRODUCT_ID, 10, 3, 2, 1, NOW_UTC.minusMinutes(5), NOW_UTC.plusHours(1)),
        new SaleMemberUsage(SALE_ID, BUYER_ID, 1, 0),
        new ReservationHeldTotals(2, 1),
        new OrderAllocationTotals(0, 1, 0, 0));

    doAnswer(
            invocation -> {
              NewOrderReservation cmd = invocation.getArgument(0);
              cmd.setId(901L);
              return 1;
            })
        .when(mapper)
        .insertReservation(any(NewOrderReservation.class));

    OrderReservationResult result =
        service.createReservation(
            BUYER_ID, new CreateOrderReservationRequest(UUID_1, String.valueOf(SALE_ID), 2));

    assertThat(result.created()).isTrue();
    assertThat(result.reservation().id()).isEqualTo(901L);
    assertThat(result.reservation().state()).isEqualTo(OrderReservationState.HELD);
    assertThat(result.reservation().createdAt()).isEqualTo(NOW_UTC);
    assertThat(result.reservation().expiresAt()).isEqualTo(NOW_UTC.plusMinutes(30));

    InOrder order = inOrder(mapper);
    order.verify(mapper).findByBuyerIdAndClientRequestId(BUYER_ID, UUID_1);
    order.verify(mapper).findProductIdBySaleId(SALE_ID);
    order.verify(mapper).lockProductWithCertificationPolicy(PRODUCT_ID);
    order.verify(mapper).lockSaleById(SALE_ID);
    order.verify(mapper).insertSaleMemberUsageIfAbsent(SALE_ID, BUYER_ID);
    order.verify(mapper).lockSaleMemberUsage(SALE_ID, BUYER_ID);
    order.verify(mapper).findByBuyerIdAndClientRequestId(BUYER_ID, UUID_1);
    order.verify(mapper).findProductChecks(PRODUCT_ID);
    order.verify(mapper).sumHeldReservations(SALE_ID, BUYER_ID);
    order.verify(mapper).sumActiveOrderAllocations(SALE_ID, BUYER_ID);
    order.verify(mapper).insertReservation(any(NewOrderReservation.class));
    order.verify(mapper).incrementSaleHeldQuantity(SALE_ID, 2);
    order.verify(mapper).incrementMemberHeldQuantity(SALE_ID, BUYER_ID, 2);
  }

  @Test
  void returnsExistingReservationOnIdempotentReplayAndRejectsDifferentInput() {
    OrderReservation existing =
        new OrderReservation(
            901L,
            BUYER_ID,
            SALE_ID,
            2,
            UUID_1,
            OrderReservationState.CONSUMED,
            NOW_UTC.plusMinutes(20),
            NOW_UTC.minusMinutes(5),
            null,
            NOW_UTC.minusMinutes(10),
            NOW_UTC.minusMinutes(5));
    when(mapper.findByBuyerIdAndClientRequestId(BUYER_ID, UUID_1))
        .thenReturn(Optional.of(existing));

    OrderReservationResult replay =
        service.createReservation(
            BUYER_ID, new CreateOrderReservationRequest(UUID_1, String.valueOf(SALE_ID), 2));
    assertThat(replay.created()).isFalse();
    assertThat(replay.reservation().state()).isEqualTo(OrderReservationState.CONSUMED);
    verify(mapper, never()).lockSaleById(any(Long.class));

    assertThatThrownBy(() ->
            service.createReservation(
                BUYER_ID, new CreateOrderReservationRequest(UUID_1, String.valueOf(SALE_ID), 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.IDEMPOTENCY_CONFLICT);

    assertThatThrownBy(() ->
            service.createReservation(
                BUYER_ID, new CreateOrderReservationRequest(UUID_1, "999", 2)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.IDEMPOTENCY_CONFLICT);
  }

  @Test
  void convergesOnDuplicateKeyRaceBetweenConcurrentRequests() {
    stubValidSaleEnvironment(
        new SaleLockTarget(
            SALE_ID, 20L, PRODUCT_ID, 10, 3, 0, 0, NOW_UTC.minusMinutes(1), NOW_UTC.plusHours(1)),
        new SaleMemberUsage(SALE_ID, BUYER_ID, 0, 0),
        new ReservationHeldTotals(0, 0),
        new OrderAllocationTotals(0, 0, 0, 0));

    OrderReservation winner =
        new OrderReservation(
            901L,
            BUYER_ID,
            SALE_ID,
            1,
            UUID_1,
            OrderReservationState.HELD,
            NOW_UTC.plusMinutes(30),
            null,
            null,
            NOW_UTC,
            NOW_UTC);
    when(mapper.findByBuyerIdAndClientRequestId(BUYER_ID, UUID_1))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(winner));
    when(mapper.insertReservation(any(NewOrderReservation.class)))
        .thenThrow(new DuplicateKeyException("uq_order_reservations_1"));

    OrderReservationResult result =
        service.createReservation(
            BUYER_ID, new CreateOrderReservationRequest(UUID_1, String.valueOf(SALE_ID), 1));
    assertThat(result.created()).isFalse();
    assertThat(result.reservation().id()).isEqualTo(901L);
  }

  @Test
  void enforcesInclusiveStartAndExclusiveEndPeriodBoundaries() {
    // starts_at == now -> allowed
    stubValidSaleEnvironment(
        new SaleLockTarget(SALE_ID, 20L, PRODUCT_ID, 5, 2, 0, 0, NOW_UTC, NOW_UTC.plusMinutes(10)),
        new SaleMemberUsage(SALE_ID, BUYER_ID, 0, 0),
        new ReservationHeldTotals(0, 0),
        new OrderAllocationTotals(0, 0, 0, 0));
    doAnswer(
            invocation -> {
              invocation.<NewOrderReservation>getArgument(0).setId(902L);
              return 1;
            })
        .when(mapper)
        .insertReservation(any(NewOrderReservation.class));

    OrderReservationResult atStart =
        service.createReservation(
            BUYER_ID, new CreateOrderReservationRequest(UUID_1, String.valueOf(SALE_ID), 1));
    assertThat(atStart.created()).isTrue();

    // now < starts_at -> SALE_NOT_STARTED
    stubValidSaleEnvironment(
        new SaleLockTarget(
            SALE_ID, 20L, PRODUCT_ID, 5, 2, 0, 0, NOW_UTC.plusNanos(1000), NOW_UTC.plusHours(1)),
        new SaleMemberUsage(SALE_ID, BUYER_ID, 0, 0),
        new ReservationHeldTotals(0, 0),
        new OrderAllocationTotals(0, 0, 0, 0));
    assertThatThrownBy(() ->
            service.createReservation(
                BUYER_ID, new CreateOrderReservationRequest(UUID_1, String.valueOf(SALE_ID), 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.SALE_NOT_STARTED);

    // now == ends_at -> SALE_ENDED
    stubValidSaleEnvironment(
        new SaleLockTarget(SALE_ID, 20L, PRODUCT_ID, 5, 2, 0, 0, NOW_UTC.minusHours(1), NOW_UTC),
        new SaleMemberUsage(SALE_ID, BUYER_ID, 0, 0),
        new ReservationHeldTotals(0, 0),
        new OrderAllocationTotals(0, 0, 0, 0));
    assertThatThrownBy(() ->
            service.createReservation(
                BUYER_ID, new CreateOrderReservationRequest(UUID_1, String.valueOf(SALE_ID), 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.SALE_ENDED);
  }

  @Test
  void blocksNewReservationWhenSaleOrMemberAggregatesMismatchAndDoesNotOverwrite() {
    stubValidSaleEnvironment(
        new SaleLockTarget(
            SALE_ID, 20L, PRODUCT_ID, 10, 5, 3, 0, NOW_UTC.minusMinutes(5), NOW_UTC.plusHours(1)),
        new SaleMemberUsage(SALE_ID, BUYER_ID, 0, 0),
        new ReservationHeldTotals(2, 0),
        new OrderAllocationTotals(0, 0, 0, 0));

    assertThatThrownBy(() ->
            service.createReservation(
                BUYER_ID, new CreateOrderReservationRequest(UUID_1, String.valueOf(SALE_ID), 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INTERNAL_ERROR);

    verify(mapper, never()).insertReservation(any());
    verify(mapper, never()).incrementSaleHeldQuantity(any(Long.class), any(Integer.class));
    verify(mapper, never())
        .incrementMemberHeldQuantity(any(Long.class), any(Long.class), any(Integer.class));
  }

  @Test
  void rejectsSoldOutAndMemberLimitExceededIncludingZeroLimit() {
    // supply 0 -> SOLD_OUT
    stubValidSaleEnvironment(
        new SaleLockTarget(
            SALE_ID, 20L, PRODUCT_ID, 0, 0, 0, 0, NOW_UTC.minusMinutes(5), NOW_UTC.plusHours(1)),
        new SaleMemberUsage(SALE_ID, BUYER_ID, 0, 0),
        new ReservationHeldTotals(0, 0),
        new OrderAllocationTotals(0, 0, 0, 0));
    assertThatThrownBy(() ->
            service.createReservation(
                BUYER_ID, new CreateOrderReservationRequest(UUID_1, String.valueOf(SALE_ID), 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.SOLD_OUT);

    // per_member_limit 0 with stock available -> MEMBER_LIMIT_EXCEEDED
    stubValidSaleEnvironment(
        new SaleLockTarget(
            SALE_ID, 20L, PRODUCT_ID, 5, 0, 0, 0, NOW_UTC.minusMinutes(5), NOW_UTC.plusHours(1)),
        new SaleMemberUsage(SALE_ID, BUYER_ID, 0, 0),
        new ReservationHeldTotals(0, 0),
        new OrderAllocationTotals(0, 0, 0, 0));
    assertThatThrownBy(() ->
            service.createReservation(
                BUYER_ID, new CreateOrderReservationRequest(UUID_1, String.valueOf(SALE_ID), 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.MEMBER_LIMIT_EXCEEDED);
  }

  @Test
  void rejectsHugeOverflowSaleIdWithInvalidInput() {
    assertThatThrownBy(() ->
            service.createReservation(
                BUYER_ID,
                new CreateOrderReservationRequest(UUID_1, "999999999999999999999999999999", 1)))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);
  }

  @Test
  void releasesHeldReservationFollowingLockOrderAndDecrementsHeldAggregates() {
    OrderReservation held =
        new OrderReservation(
            901L,
            BUYER_ID,
            SALE_ID,
            2,
            UUID_1,
            OrderReservationState.HELD,
            NOW_UTC.plusMinutes(25),
            null,
            null,
            NOW_UTC.minusMinutes(5),
            NOW_UTC.minusMinutes(5));
    when(mapper.findById(901L)).thenReturn(Optional.of(held));
    when(mapper.lockSaleById(SALE_ID))
        .thenReturn(
            Optional.of(
                new SaleLockTarget(
                    SALE_ID,
                    20L,
                    PRODUCT_ID,
                    10,
                    2,
                    2,
                    0,
                    NOW_UTC.minusMinutes(10),
                    NOW_UTC.plusHours(1))));
    when(mapper.lockSaleMemberUsage(SALE_ID, BUYER_ID))
        .thenReturn(Optional.of(new SaleMemberUsage(SALE_ID, BUYER_ID, 2, 0)));
    when(mapper.lockReservationById(901L)).thenReturn(Optional.of(held));
    when(mapper.releaseHeldReservation(901L, NOW_UTC)).thenReturn(1);
    when(mapper.decrementSaleHeldQuantity(SALE_ID, 2)).thenReturn(1);
    when(mapper.decrementMemberHeldQuantity(SALE_ID, BUYER_ID, 2)).thenReturn(1);

    OrderReservation released = service.releaseReservation(BUYER_ID, "901");

    assertThat(released.state()).isEqualTo(OrderReservationState.RELEASED);
    assertThat(released.releasedAt()).isEqualTo(NOW_UTC);

    InOrder order = inOrder(mapper);
    order.verify(mapper).findById(901L);
    order.verify(mapper).lockSaleById(SALE_ID);
    order.verify(mapper).lockSaleMemberUsage(SALE_ID, BUYER_ID);
    order.verify(mapper).lockReservationById(901L);
    order.verify(mapper).releaseHeldReservation(901L, NOW_UTC);
    order.verify(mapper).decrementSaleHeldQuantity(SALE_ID, 2);
    order.verify(mapper).decrementMemberHeldQuantity(SALE_ID, BUYER_ID, 2);
  }

  @Test
  void returnsReleasedReservationIdempotentlyWithoutDoubleDecrement() {
    OrderReservation alreadyReleased =
        new OrderReservation(
            901L,
            BUYER_ID,
            SALE_ID,
            2,
            UUID_1,
            OrderReservationState.RELEASED,
            NOW_UTC.plusMinutes(25),
            null,
            NOW_UTC.minusMinutes(1),
            NOW_UTC.minusMinutes(5),
            NOW_UTC.minusMinutes(1));
    when(mapper.findById(901L)).thenReturn(Optional.of(alreadyReleased));
    when(mapper.lockSaleById(SALE_ID))
        .thenReturn(
            Optional.of(
                new SaleLockTarget(
                    SALE_ID,
                    20L,
                    PRODUCT_ID,
                    10,
                    2,
                    0,
                    0,
                    NOW_UTC.minusMinutes(10),
                    NOW_UTC.plusHours(1))));
    when(mapper.lockSaleMemberUsage(SALE_ID, BUYER_ID))
        .thenReturn(Optional.of(new SaleMemberUsage(SALE_ID, BUYER_ID, 0, 0)));
    when(mapper.lockReservationById(901L)).thenReturn(Optional.of(alreadyReleased));

    OrderReservation result = service.releaseReservation(BUYER_ID, "901");

    assertThat(result).isEqualTo(alreadyReleased);
    verify(mapper, never()).releaseHeldReservation(any(Long.class), any(LocalDateTime.class));
    verify(mapper, never()).decrementSaleHeldQuantity(any(Long.class), any(Integer.class));
    verify(mapper, never())
        .decrementMemberHeldQuantity(any(Long.class), any(Long.class), any(Integer.class));
  }

  @Test
  void rejectsConsumedOrNotFoundOrForeignOrInvalidReservationOnRelease() {
    // CONSUMED -> 409 RESERVATION_NOT_AVAILABLE
    OrderReservation consumed =
        new OrderReservation(
            902L,
            BUYER_ID,
            SALE_ID,
            1,
            UUID_1,
            OrderReservationState.CONSUMED,
            NOW_UTC.plusMinutes(20),
            NOW_UTC.minusMinutes(2),
            null,
            NOW_UTC.minusMinutes(5),
            NOW_UTC.minusMinutes(2));
    when(mapper.findById(902L)).thenReturn(Optional.of(consumed));
    when(mapper.lockSaleById(SALE_ID))
        .thenReturn(
            Optional.of(
                new SaleLockTarget(
                    SALE_ID,
                    20L,
                    PRODUCT_ID,
                    10,
                    2,
                    1,
                    0,
                    NOW_UTC.minusMinutes(10),
                    NOW_UTC.plusHours(1))));
    when(mapper.lockSaleMemberUsage(SALE_ID, BUYER_ID))
        .thenReturn(Optional.of(new SaleMemberUsage(SALE_ID, BUYER_ID, 1, 0)));
    when(mapper.lockReservationById(902L)).thenReturn(Optional.of(consumed));

    assertThatThrownBy(() -> service.releaseReservation(BUYER_ID, "902"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(OrderErrorCode.RESERVATION_NOT_AVAILABLE);

    // Foreign owner -> 404 RESOURCE_NOT_FOUND
    OrderReservation otherBuyerReservation =
        new OrderReservation(
            903L,
            999L,
            SALE_ID,
            1,
            UUID_1,
            OrderReservationState.HELD,
            NOW_UTC.plusMinutes(20),
            null,
            null,
            NOW_UTC.minusMinutes(5),
            NOW_UTC.minusMinutes(5));
    when(mapper.findById(903L)).thenReturn(Optional.of(otherBuyerReservation));
    assertThatThrownBy(() -> service.releaseReservation(BUYER_ID, "903"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    // Missing -> 404 RESOURCE_NOT_FOUND
    when(mapper.findById(904L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.releaseReservation(BUYER_ID, "904"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);

    // Invalid id -> 400 INVALID_INPUT
    assertThatThrownBy(() -> service.releaseReservation(BUYER_ID, "0"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);
    assertThatThrownBy(() -> service.releaseReservation(BUYER_ID, "not-a-number"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);
  }

  private void stubValidSaleEnvironment(
      SaleLockTarget sale,
      SaleMemberUsage usage,
      ReservationHeldTotals heldTotals,
      OrderAllocationTotals orderTotals) {
    when(mapper.findByBuyerIdAndClientRequestId(BUYER_ID, UUID_1)).thenReturn(Optional.empty());
    when(mapper.findProductIdBySaleId(SALE_ID)).thenReturn(Optional.of(PRODUCT_ID));
    when(mapper.lockProductWithCertificationPolicy(PRODUCT_ID))
        .thenReturn(
            Optional.of(
                new ProductLockTarget(
                    PRODUCT_ID, 101L, "SAFETY_CONFIRMATION", false, false, true)));
    when(mapper.lockSaleById(SALE_ID)).thenReturn(Optional.of(sale));
    when(mapper.lockSaleMemberUsage(SALE_ID, BUYER_ID)).thenReturn(Optional.of(usage));
    when(mapper.findProductChecks(PRODUCT_ID))
        .thenReturn(
            List.of(
                new ProductCheckSnapshot("CERTIFICATION", "SUCCESS", "MATCH", false),
                new ProductCheckSnapshot("RECALL", "EMPTY", "NOT_APPLICABLE", false)));
    when(mapper.sumHeldReservations(SALE_ID, BUYER_ID)).thenReturn(heldTotals);
    when(mapper.sumActiveOrderAllocations(SALE_ID, BUYER_ID)).thenReturn(orderTotals);
  }
}
