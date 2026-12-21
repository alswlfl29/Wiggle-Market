package com.ssafy.market.message.domain;

import java.time.LocalDateTime;

public record TradeReservationSnapshot(
    long id,
    long postId,
    long reservedMemberId,
    String reservedMemberNickname,
    String status,
    LocalDateTime createdAt,
    LocalDateTime endedAt) {}
