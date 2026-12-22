package com.ssafy.market.batch.domain;

import java.time.LocalDateTime;

public record PaymentOperationLogRow(
    Long id,
    Long orderId,
    String kind,
    String origin,
    String status,
    Integer attemptCount,
    String providerErrorCode,
    LocalDateTime nextCheckAt,
    LocalDateTime leaseUntil,
    LocalDateTime finishedAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
