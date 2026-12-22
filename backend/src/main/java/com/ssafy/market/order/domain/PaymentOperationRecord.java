package com.ssafy.market.order.domain;

import java.time.LocalDateTime;

public record PaymentOperationRecord(
    long id,
    long orderId,
    String kind,
    String origin,
    String requestId,
    String idempotencyKey,
    String status,
    int attemptCount,
    LocalDateTime nextCheckAt,
    LocalDateTime leaseUntil,
    String providerErrorCode,
    LocalDateTime finishedAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
