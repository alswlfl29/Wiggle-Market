package com.ssafy.market.trade.dto.response;

public record TradeReservationConfirmResponse(
    TradeReservationResponse reservation,
    String postStatus,
    TradeSystemMessageResponse systemMessage) {}
