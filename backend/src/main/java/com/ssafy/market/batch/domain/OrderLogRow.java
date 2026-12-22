package com.ssafy.market.batch.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderLogRow(
    Long id,
    Long reservationId,
    String orderNumber,
    Long saleId,
    BigDecimal unitPrice,
    Integer quantity,
    BigDecimal deliveryFee,
    BigDecimal totalAmount,
    String status,
    String allocationState,
    String paymentProvider,
    String paymentStatus,
    String cancelOrigin,
    LocalDateTime expiresAt,
    LocalDateTime paidAt,
    LocalDateTime cancelledAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
