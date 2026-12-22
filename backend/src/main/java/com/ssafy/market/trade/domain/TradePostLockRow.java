package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public record TradePostLockRow(
    long id,
    long authorId,
    long categoryId,
    long regionId,
    TradeType tradeType,
    String title,
    String body,
    long price,
    String meetingPlace,
    TradeStatus status,
    LocalDateTime deletedAt) {}
