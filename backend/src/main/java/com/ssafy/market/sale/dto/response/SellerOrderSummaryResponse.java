package com.ssafy.market.sale.dto.response;

public record SellerOrderSummaryResponse(
    String id,
    String orderNumber,
    String saleId,
    String productName,
    int quantity,
    long unitPrice,
    long deliveryFee,
    long totalAmount,
    String status,
    String paymentStatus,
    String allocationState,
    String createdAt,
    String expiresAt,
    String paidAt,
    String cancelledAt,
    String buyerNameMasked) {}
