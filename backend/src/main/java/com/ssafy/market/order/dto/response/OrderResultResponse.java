package com.ssafy.market.order.dto.response;

public record OrderResultResponse(
    OrderDetailResponse order, String result, Integer nextCheckAfterSeconds) {}
