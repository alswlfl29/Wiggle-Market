package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public record MyTradePostRow(
    long id,
    String title,
    TradeType tradeType,
    long price,
    TradeStatus status,
    long regionId,
    long categoryId,
    Long imageId,
    String imagePurpose,
    String imageMimeType,
    Long imageByteSize,
    LocalDateTime imageCreatedAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt,
    int conversationCount,
    int newMessageCount) {}
