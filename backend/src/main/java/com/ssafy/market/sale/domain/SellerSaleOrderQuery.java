package com.ssafy.market.sale.domain;

import com.ssafy.market.order.domain.OrderStatus;
import java.time.LocalDateTime;

public record SellerSaleOrderQuery(
    long sellerId,
    long saleId,
    String keywordLike,
    LocalDateTime fromUtc,
    LocalDateTime toUtc,
    OrderStatus status,
    int limitPlusOne,
    long offset) {}
