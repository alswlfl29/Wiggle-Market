package com.ssafy.market.trade.dto.response;

public record TradeReservationActionResponse(
    TradeReservationResponse reservation,
    String postStatus,
    TradeSystemMessageResponse systemMessage) {}
