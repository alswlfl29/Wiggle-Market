package com.ssafy.market.sale.domain;

import java.time.LocalDateTime;

public record SellerSaleQuestionQuery(
    long sellerId,
    long saleId,
    String keywordLike,
    LocalDateTime fromUtc,
    LocalDateTime toUtc,
    String answerStatus,
    int limitPlusOne,
    long offset) {}
