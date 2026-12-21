package com.ssafy.market.order.domain;

public record SaleMemberUsage(long saleId, long memberId, int heldQuantity, int paidQuantity) {}
