package com.ssafy.market.sale.domain;

import java.time.LocalDateTime;

public record SellerSaleCountQuery(
    long sellerId,
    String keywordLike,
    SellerQuestionFilter questionFilter,
    LocalDateTime fromUtc,
    LocalDateTime toUtc,
    LocalDateTime nowUtc) {}
