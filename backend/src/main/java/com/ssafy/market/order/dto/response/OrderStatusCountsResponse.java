package com.ssafy.market.order.dto.response;

public record OrderStatusCountsResponse(
    long all, long paymentPending, long paid, long failed, long expired, long cancelled) {}
