package com.ssafy.market.order.domain;

import java.time.LocalDateTime;

public record OrderListQuery(
    long buyerId,
    OrderStatus status,
    LocalDateTime fromUtc,
    LocalDateTime toUtc,
    int limit,
    long offset) {}
