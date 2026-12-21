package com.ssafy.market.order.dto.response;

public record OrderSummaryResponse(
    String id,
    String orderNumber,
    String saleId,
    String productName,
    int quantity,
    long unitPrice,
    long deliveryFee,
    long totalAmount,
    String status,
    String paymentProvider,
    String paymentStatus,
    String allocationState,
    String cancelOrigin,
    String createdAt,
    String updatedAt,
    String expiresAt,
    String paidAt,
    String cancelledAt) {}
