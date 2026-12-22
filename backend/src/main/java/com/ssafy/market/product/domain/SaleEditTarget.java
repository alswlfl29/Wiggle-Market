package com.ssafy.market.product.domain;

import java.time.LocalDateTime;

public record SaleEditTarget(
    long id,
    long productId,
    long sellerId,
    int version,
    LocalDateTime startsAt,
    LocalDateTime createdAt,
    int heldQuantity,
    int soldQuantity) {}
