package com.ssafy.market.order.domain;

import java.time.LocalDateTime;

public record OrderPaymentOperationSummary(
    long id,
    String kind,
    String origin,
    String status,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
