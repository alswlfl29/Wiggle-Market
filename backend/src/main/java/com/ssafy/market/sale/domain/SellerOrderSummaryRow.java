package com.ssafy.market.sale.domain;

import com.ssafy.market.order.domain.OrderAllocationState;
import com.ssafy.market.order.domain.OrderStatus;
import com.ssafy.market.order.domain.PaymentStatus;
import java.time.LocalDateTime;

public record SellerOrderSummaryRow(
    long id,
    String orderNumber,
    long saleId,
    String productName,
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
    String recipientNameEnc) {}
