package com.ssafy.market.sale.domain;

import java.time.LocalDateTime;

public record SellerSaleQuestionCountQuery(
    long sellerId, long saleId, String keywordLike, LocalDateTime fromUtc, LocalDateTime toUtc) {}
