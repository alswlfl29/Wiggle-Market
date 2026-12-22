package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public record UpdateTradePostCommand(
    long id,
    long categoryId,
    long regionId,
    TradeType tradeType,
    String title,
    String body,
    long price,
    String meetingPlace,
    LocalDateTime updatedAt) {}
