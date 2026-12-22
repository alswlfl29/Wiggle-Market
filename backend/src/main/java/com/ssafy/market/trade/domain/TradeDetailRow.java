package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public record TradeDetailRow(
    long id,
    String title,
    TradeType tradeType,
    long price,
    TradeStatus status,
    long regionId,
    long categoryId,
    String body,
    String meetingPlace,
    long authorId,
    String authorNickname,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
