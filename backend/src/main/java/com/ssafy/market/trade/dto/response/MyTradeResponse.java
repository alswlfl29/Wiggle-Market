package com.ssafy.market.trade.dto.response;

public record MyTradeResponse(
    MyTradePostSummaryResponse post, TradeReservationResponse reservation, String perspective) {}
