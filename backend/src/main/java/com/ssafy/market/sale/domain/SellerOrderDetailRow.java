package com.ssafy.market.sale.domain;

import com.ssafy.market.order.domain.OrderAllocationState;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.PaymentStatus;
import java.time.LocalDateTime;

public record SellerOrderDetailRow(
    long id,
    String orderNumber,
    long saleId,
    int quantity,
    long unitPrice,
    long deliveryFee,
    long totalAmount,
    OrderStatus status,
    PaymentStatus paymentStatus,
    OrderAllocationState allocationState,
    LocalDateTime createdAt,
    LocalDateTime expiresAt,
    LocalDateTime paidAt,
    LocalDateTime cancelledAt,
    String productSnapshotJson,
    String dispatchNotice,
    String recipientNameEnc,
    String phoneEnc,
    String roadAddressEnc,
    String detailAddressEnc) {

  @Override
  public String toString() {
    return "SellerOrderDetailRow{id="
        + id
        + ", orderNumber="
        + orderNumber
        + ", saleId="
        + saleId
        + ", status="
        + status
        + ", paymentStatus="
        + paymentStatus
        + ", allocationState="
        + allocationState
        + "}";
  }
}
