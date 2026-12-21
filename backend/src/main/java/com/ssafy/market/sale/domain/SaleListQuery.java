package com.ssafy.market.sale.domain;

import java.time.LocalDateTime;
import java.util.List;

public record SaleListQuery(
    String keywordLike,
    List<Long> categoryIds,
    SaleDisplayStatus displayStatus,
    Long minPrice,
    Long maxPrice,
    SaleSort sort,
    LocalDateTime nowUtc,
    int limitPlusOne,
    long offset) {}
