package com.ssafy.market.order.mapper;

import com.ssafy.market.order.domain.OrderAllocationTarget;
import com.ssafy.market.order.domain.OrderExpirationTarget;
import com.ssafy.market.order.domain.OrderReservation;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderExpirationMapper {

  List<OrderAllocationTarget> findExpiredHeldReservations(
      @Param("now") LocalDateTime now, @Param("limit") int limit);

  List<OrderAllocationTarget> findExpiredReadyOrders(
      @Param("now") LocalDateTime now, @Param("limit") int limit);

  Optional<OrderAllocationTarget> findReservationTargetById(
      @Param("reservationId") long reservationId);

  Optional<OrderAllocationTarget> findOrderTargetById(@Param("orderId") long orderId);

  Optional<Long> lockSaleById(@Param("saleId") long saleId);

  Optional<Integer> lockSaleMemberUsage(
      @Param("saleId") long saleId, @Param("memberId") long memberId);

  Optional<OrderReservation> lockReservationById(@Param("reservationId") long reservationId);

  Optional<OrderExpirationTarget> lockOrderById(@Param("orderId") long orderId);

  Optional<Long> findAnyPaymentOperationId(@Param("orderId") long orderId);

  int releaseExpiredReservation(
      @Param("reservationId") long reservationId, @Param("releasedAt") LocalDateTime releasedAt);

  int expireReadyOrder(@Param("orderId") long orderId, @Param("expiredAt") LocalDateTime expiredAt);

  int decrementSaleHeldQuantity(@Param("saleId") long saleId, @Param("quantity") int quantity);

  int decrementMemberHeldQuantity(
      @Param("saleId") long saleId,
      @Param("memberId") long memberId,
      @Param("quantity") int quantity);
}
