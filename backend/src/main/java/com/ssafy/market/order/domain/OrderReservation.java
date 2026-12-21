package com.ssafy.market.order.domain;

import java.time.LocalDateTime;

public record OrderReservation(
    Long id,
    long buyerId,
    long saleId,
    int quantity,
    String clientRequestId,
    OrderReservationState state,
    LocalDateTime expiresAt,
    LocalDateTime consumedAt,
    LocalDateTime releasedAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
