package com.ssafy.market.order.mapper;

import com.ssafy.market.order.domain.NewOrderReservation;
import com.ssafy.market.order.domain.OrderAllocationTotals;
import com.ssafy.market.order.domain.OrderReservation;
import com.ssafy.market.order.domain.ProductCheckSnapshot;
import com.ssafy.market.order.domain.ProductLockTarget;
import com.ssafy.market.order.domain.ReservationHeldTotals;
import com.ssafy.market.order.domain.SaleLockTarget;
import com.ssafy.market.order.domain.SaleMemberUsage;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderReservationMapper {

  Optional<OrderReservation> findByBuyerIdAndClientRequestId(
      @Param("buyerId") long buyerId, @Param("clientRequestId") String clientRequestId);

  Optional<OrderReservation> findById(@Param("reservationId") long reservationId);

  Optional<OrderReservation> lockReservationById(@Param("reservationId") long reservationId);

  Optional<Long> findProductIdBySaleId(@Param("saleId") long saleId);

  Optional<ProductLockTarget> lockProductWithCertificationPolicy(
      @Param("productId") long productId);

  List<ProductCheckSnapshot> findProductChecks(@Param("productId") long productId);

  Optional<SaleLockTarget> lockSaleById(@Param("saleId") long saleId);

  int insertSaleMemberUsageIfAbsent(@Param("saleId") long saleId, @Param("memberId") long memberId);

  Optional<SaleMemberUsage> lockSaleMemberUsage(
      @Param("saleId") long saleId, @Param("memberId") long memberId);

  ReservationHeldTotals sumHeldReservations(
      @Param("saleId") long saleId, @Param("buyerId") long buyerId);

  OrderAllocationTotals sumActiveOrderAllocations(
      @Param("saleId") long saleId, @Param("buyerId") long buyerId);

  int insertReservation(NewOrderReservation reservation);

  int incrementSaleHeldQuantity(@Param("saleId") long saleId, @Param("quantity") int quantity);

  int incrementMemberHeldQuantity(
      @Param("saleId") long saleId,
      @Param("memberId") long memberId,
      @Param("quantity") int quantity);

  int releaseHeldReservation(
      @Param("reservationId") long reservationId, @Param("releasedAt") LocalDateTime releasedAt);

  int decrementSaleHeldQuantity(@Param("saleId") long saleId, @Param("quantity") int quantity);

  int decrementMemberHeldQuantity(
      @Param("saleId") long saleId,
      @Param("memberId") long memberId,
      @Param("quantity") int quantity);
}
