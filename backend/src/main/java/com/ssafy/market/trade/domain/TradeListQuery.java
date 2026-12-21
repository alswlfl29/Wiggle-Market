package com.ssafy.market.trade.domain;

import java.util.List;

public record TradeListQuery(
    String keywordLike,
    TradeType tradeType,
    List<Long> categoryIds,
    List<Long> regionIds,
    Long minPrice,
    Long maxPrice,
    boolean excludeCompleted,
    TradeSort sort,
    int limitPlusOne,
    long offset) {}
