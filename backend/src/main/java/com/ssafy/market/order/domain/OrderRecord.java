package com.ssafy.market.order.domain;

import java.time.LocalDateTime;

public record OrderRecord(
    Long id,
    long reservationId,
    String orderNumber,
    long saleId,
    long buyerId,
    String clientRequestId,
    long unitPrice,
    int quantity,
    long deliveryFee,
    long totalAmount,
    String productSnapshotJson,
    String dispatchNotice,
    OrderStatus status,
    OrderAllocationState allocationState,
    LocalDateTime expiresAt,
    LocalDateTime paidAt,
    LocalDateTime cancelledAt,
    PaymentProvider paymentProvider,
    String paymentKey,
    PaymentStatus paymentStatus,
    String cancelOrigin,
    String recipientNameEnc,
    String phoneEnc,
    String postalCode,
    String roadAddressEnc,
    String detailAddressEnc,
    String deliveryRequestEnc,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {

  @Override
  public String toString() {
    return "OrderRecord{id="
        + id
        + ", reservationId="
        + reservationId
        + ", orderNumber="
        + orderNumber
        + ", saleId="
        + saleId
        + ", buyerId="
        + buyerId
        + ", status="
        + status
        + ", paymentStatus="
        + paymentStatus
        + ", allocationState="
        + allocationState
        + "}";
  }
}
