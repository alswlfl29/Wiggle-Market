package com.ssafy.market.order.domain;

import java.time.LocalDateTime;

public record SaleLockTarget(
    long id,
    long sellerId,
    long productId,
    int supplyQuantity,
    int perMemberLimit,
    int heldQuantity,
    int soldQuantity,
    LocalDateTime startsAt,
    LocalDateTime endsAt) {}
