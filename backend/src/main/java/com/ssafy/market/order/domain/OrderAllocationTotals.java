package com.ssafy.market.order.domain;

public record OrderAllocationTotals(
    long saleHeldQuantity,
    long saleSoldQuantity,
    long memberHeldQuantity,
    long memberSoldQuantity) {}
