package com.ssafy.market.sale.domain;

import java.time.LocalDateTime;

public record SellerSaleListQuery(
    long sellerId,
    String keywordLike,
    SaleDisplayStatus displayStatus,
    SellerQuestionFilter questionFilter,
    LocalDateTime fromUtc,
    LocalDateTime toUtc,
    LocalDateTime nowUtc,
    int limitPlusOne,
    long offset) {}
