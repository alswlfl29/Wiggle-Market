package com.ssafy.market.order.domain;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
public class NewOrder {

  @Setter private Long id;
  private final long reservationId;
  private final String orderNumber;
  private final long saleId;
  private final long buyerId;
  private final String clientRequestId;
  private final long unitPrice;
  private final int quantity;
  private final long deliveryFee;
  private final long totalAmount;
  private final String productSnapshotJson;
  private final String dispatchNotice;
  private final OrderStatus status;
  private final OrderAllocationState allocationState;
  private final LocalDateTime expiresAt;
  private final LocalDateTime paidAt;
  private final PaymentProvider paymentProvider;
  private final PaymentStatus paymentStatus;
  private final String recipientNameEnc;
  private final String phoneEnc;
  private final String postalCode;
  private final String roadAddressEnc;
  private final String detailAddressEnc;
  private final String deliveryRequestEnc;
  private final LocalDateTime createdAt;

  public NewOrder(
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
      PaymentProvider paymentProvider,
      PaymentStatus paymentStatus,
      String recipientNameEnc,
      String phoneEnc,
      String postalCode,
      String roadAddressEnc,
      String detailAddressEnc,
      String deliveryRequestEnc,
      LocalDateTime createdAt) {
    this.reservationId = reservationId;
    this.orderNumber = orderNumber;
    this.saleId = saleId;
    this.buyerId = buyerId;
    this.clientRequestId = clientRequestId;
    this.unitPrice = unitPrice;
    this.quantity = quantity;
    this.deliveryFee = deliveryFee;
    this.totalAmount = totalAmount;
    this.productSnapshotJson = productSnapshotJson;
    this.dispatchNotice = dispatchNotice;
    this.status = status;
    this.allocationState = allocationState;
    this.expiresAt = expiresAt;
    this.paidAt = paidAt;
    this.paymentProvider = paymentProvider;
    this.paymentStatus = paymentStatus;
    this.recipientNameEnc = recipientNameEnc;
    this.phoneEnc = phoneEnc;
    this.postalCode = postalCode;
    this.roadAddressEnc = roadAddressEnc;
    this.detailAddressEnc = detailAddressEnc;
    this.deliveryRequestEnc = deliveryRequestEnc;
    this.createdAt = createdAt;
  }

  public OrderRecord toOrderRecord() {
    return new OrderRecord(
        id,
        reservationId,
        orderNumber,
        saleId,
        buyerId,
        clientRequestId,
        unitPrice,
        quantity,
        deliveryFee,
        totalAmount,
        productSnapshotJson,
        dispatchNotice,
        status,
        allocationState,
        expiresAt,
        paidAt,
        null,
        paymentProvider,
        null,
        paymentStatus,
        null,
        recipientNameEnc,
        phoneEnc,
        postalCode,
        roadAddressEnc,
        detailAddressEnc,
        deliveryRequestEnc,
        createdAt,
        createdAt);
  }
}
