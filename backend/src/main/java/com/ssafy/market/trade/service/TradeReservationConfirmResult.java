package com.ssafy.market.trade.service;

import com.ssafy.market.trade.dto.response.TradeReservationConfirmResponse;

public record TradeReservationConfirmResult(
    TradeReservationConfirmResponse response, boolean created) {}
