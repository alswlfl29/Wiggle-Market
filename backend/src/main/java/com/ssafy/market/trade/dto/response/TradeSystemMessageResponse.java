package com.ssafy.market.trade.dto.response;

public record TradeSystemMessageResponse(
    String id,
    String conversationId,
    String kind,
    TradeMemberResponse sender,
    String sequenceNo,
    String body,
    String createdAt,
    String systemEvent) {}
