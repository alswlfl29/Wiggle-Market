package com.ssafy.market.order.mapper;

import com.ssafy.market.order.domain.NewOrder;
import com.ssafy.market.order.domain.NewPaymentOperation;
import com.ssafy.market.order.domain.OrderListQuery;
import com.ssafy.market.order.domain.OrderPaymentOperationSummary;
import com.ssafy.market.order.domain.OrderProductImageRow;
import com.ssafy.market.order.domain.OrderProductSnapshotSource;
import com.ssafy.market.order.domain.OrderRecord;
import com.ssafy.market.order.domain.OrderReservation;
import com.ssafy.market.order.domain.OrderReservationLookup;
import com.ssafy.market.order.domain.OrderSaleLockTarget;
import com.ssafy.market.order.domain.OrderStatusCountRow;
import com.ssafy.market.order.domain.OrderSummaryRow;
import com.ssafy.market.order.domain.PaymentOperationRecord;
import com.ssafy.market.order.domain.SaleMemberUsage;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderMapper {

  Optional<OrderRecord> findByBuyerIdAndClientRequestId(
      @Param("buyerId") long buyerId, @Param("clientRequestId") String clientRequestId);

  Optional<OrderRecord> findByIdAndBuyerId(
      @Param("orderId") long orderId, @Param("buyerId") long buyerId);

  Optional<OrderRecord> findById(@Param("orderId") long orderId);

  List<OrderSummaryRow> findMyOrderSummaries(OrderListQuery query);

  List<OrderStatusCountRow> countMyOrdersByStatus(
      @Param("buyerId") long buyerId,
      @Param("fromUtc") LocalDateTime fromUtc,
      @Param("toUtc") LocalDateTime toUtc);

  Optional<OrderReservationLookup> findReservationLookupById(
      @Param("reservationId") long reservationId);

  Optional<OrderSaleLockTarget> lockSaleById(@Param("saleId") long saleId);

  Optional<SaleMemberUsage> lockSaleMemberUsage(
      @Param("saleId") long saleId, @Param("memberId") long memberId);

  Optional<OrderReservation> lockReservationById(@Param("reservationId") long reservationId);

  Optional<OrderProductSnapshotSource> findProductSnapshotSource(
      @Param("productId") long productId);

  List<OrderProductImageRow> findProductGalleryImages(@Param("productId") long productId);

  int consumeReservation(
      @Param("reservationId") long reservationId, @Param("consumedAt") LocalDateTime consumedAt);

  int insertOrder(NewOrder order);

  int moveSaleHeldToSold(@Param("saleId") long saleId, @Param("quantity") int quantity);

  int moveMemberHeldToPaid(
      @Param("saleId") long saleId,
      @Param("memberId") long memberId,
      @Param("quantity") int quantity);

  Optional<OrderPaymentOperationSummary> findLatestPaymentOperation(@Param("orderId") long orderId);

  List<String> findActivePaymentOperationKinds(@Param("orderId") long orderId);

  Optional<OrderRecord> lockOrderByIdAndBuyerId(
      @Param("orderId") long orderId, @Param("buyerId") long buyerId);

  Optional<OrderRecord> lockOrderById(@Param("orderId") long orderId);

  int startOrderApproval(
      @Param("orderId") long orderId,
      @Param("paymentKey") String paymentKey,
      @Param("updatedAt") LocalDateTime updatedAt);

  int completeOrderApproval(
      @Param("orderId") long orderId,
      @Param("paidAt") LocalDateTime paidAt,
      @Param("updatedAt") LocalDateTime updatedAt);

  int completeOrderApprovalFromReady(
      @Param("orderId") long orderId,
      @Param("paymentKey") String paymentKey,
      @Param("paidAt") LocalDateTime paidAt,
      @Param("updatedAt") LocalDateTime updatedAt);

  int failOrderApproval(
      @Param("orderId") long orderId, @Param("updatedAt") LocalDateTime updatedAt);

  int failReadyOrderOnInterruption(
      @Param("orderId") long orderId, @Param("updatedAt") LocalDateTime updatedAt);

  int expireReadyOrderOnInterruption(
      @Param("orderId") long orderId, @Param("updatedAt") LocalDateTime updatedAt);

  int markOrderApprovalUnknown(
      @Param("orderId") long orderId, @Param("updatedAt") LocalDateTime updatedAt);

  int markOrderLateApprovalCancelling(
      @Param("orderId") long orderId,
      @Param("paymentKey") String paymentKey,
      @Param("paidAt") LocalDateTime paidAt,
      @Param("updatedAt") LocalDateTime updatedAt);

  int startOrderBuyerCancellation(
      @Param("orderId") long orderId, @Param("updatedAt") LocalDateTime updatedAt);

  int completeOrderCancellation(
      @Param("orderId") long orderId,
      @Param("paymentKey") String paymentKey,
      @Param("paidAt") LocalDateTime paidAt,
      @Param("cancelledAt") LocalDateTime cancelledAt,
      @Param("cancelOrigin") String cancelOrigin,
      @Param("updatedAt") LocalDateTime updatedAt);

  int markOrderCancelUnknown(
      @Param("orderId") long orderId, @Param("updatedAt") LocalDateTime updatedAt);

  int restoreOrderAfterCancelRejected(
      @Param("orderId") long orderId,
      @Param("clearCancelOrigin") boolean clearCancelOrigin,
      @Param("updatedAt") LocalDateTime updatedAt);

  int decrementSaleHeldQuantity(@Param("saleId") long saleId, @Param("quantity") int quantity);

  int decrementMemberHeldQuantity(
      @Param("saleId") long saleId,
      @Param("memberId") long memberId,
      @Param("quantity") int quantity);

  int decrementSaleSoldQuantity(@Param("saleId") long saleId, @Param("quantity") int quantity);

  int decrementMemberPaidQuantity(
      @Param("saleId") long saleId,
      @Param("memberId") long memberId,
      @Param("quantity") int quantity);

  Optional<Long> findAnyPaymentOperationId(@Param("orderId") long orderId);

  Optional<PaymentOperationRecord> findLatestActivePaymentOperation(@Param("orderId") long orderId);

  List<Long> findRecoverablePaymentOperationIds(
      @Param("nowUtc") LocalDateTime nowUtc, @Param("limit") int limit);

  int insertPaymentOperation(NewPaymentOperation operation);

  Optional<PaymentOperationRecord> lockPaymentOperationById(@Param("operationId") long operationId);

  int claimPaymentOperationLease(
      @Param("operationId") long operationId,
      @Param("leaseUntil") LocalDateTime leaseUntil,
      @Param("updatedAt") LocalDateTime updatedAt);

  int updatePaymentOperationOutcome(
      @Param("operationId") long operationId,
      @Param("status") String status,
      @Param("providerErrorCode") String providerErrorCode,
      @Param("nextCheckAt") LocalDateTime nextCheckAt,
      @Param("finishedAt") LocalDateTime finishedAt,
      @Param("updatedAt") LocalDateTime updatedAt);
}
