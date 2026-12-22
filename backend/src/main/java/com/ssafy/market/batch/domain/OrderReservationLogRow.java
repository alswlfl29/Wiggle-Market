package com.ssafy.market.batch.domain;

import java.time.LocalDateTime;

public record OrderReservationLogRow(
    Long id,
    Long saleId,
    Integer quantity,
    String state,
    LocalDateTime expiresAt,
    LocalDateTime consumedAt,
    LocalDateTime releasedAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
