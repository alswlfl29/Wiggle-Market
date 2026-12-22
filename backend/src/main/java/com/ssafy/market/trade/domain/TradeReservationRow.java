package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public record TradeReservationRow(
    long id,
    long postId,
    long reservedMemberId,
    TradeReservationStatus status,
    LocalDateTime createdAt,
    LocalDateTime endedAt) {}
