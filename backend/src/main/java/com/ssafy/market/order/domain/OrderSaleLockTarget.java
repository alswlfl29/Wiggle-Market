package com.ssafy.market.order.domain;

public record OrderSaleLockTarget(
    long id,
    long sellerId,
    long productId,
    long categoryId,
    long unitPrice,
    long deliveryFee,
    String dispatchNotice,
    int heldQuantity,
    int soldQuantity) {}
