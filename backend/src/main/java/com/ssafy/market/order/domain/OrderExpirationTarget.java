package com.ssafy.market.order.domain;

import java.time.LocalDateTime;

public record OrderExpirationTarget(
    long id,
    long saleId,
    long buyerId,
    int quantity,
    OrderStatus status,
    PaymentStatus paymentStatus,
    OrderAllocationState allocationState,
    String paymentKey,
    LocalDateTime expiresAt) {}
