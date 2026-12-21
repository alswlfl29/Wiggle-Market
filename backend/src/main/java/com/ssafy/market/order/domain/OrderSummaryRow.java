package com.ssafy.market.order.domain;

import java.time.LocalDateTime;

public record OrderSummaryRow(
    long id,
    String orderNumber,
    long saleId,
    String productName,
    int quantity,
    long unitPrice,
    long deliveryFee,
    long totalAmount,
    OrderStatus status,
    PaymentProvider paymentProvider,
    PaymentStatus paymentStatus,
    OrderAllocationState allocationState,
    String cancelOrigin,
    LocalDateTime createdAt,
    LocalDateTime updatedAt,
    LocalDateTime expiresAt,
    LocalDateTime paidAt,
    LocalDateTime cancelledAt) {}
