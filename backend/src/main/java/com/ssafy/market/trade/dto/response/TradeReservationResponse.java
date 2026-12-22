package com.ssafy.market.trade.dto.response;

public record TradeReservationResponse(
    String id,
    String postId,
    TradeMemberResponse reservedMember,
    String status,
    String createdAt,
    String endedAt) {}
