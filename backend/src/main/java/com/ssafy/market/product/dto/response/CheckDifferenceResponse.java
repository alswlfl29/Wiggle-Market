package com.ssafy.market.product.dto.response;

public record CheckDifferenceResponse(
    String field,
    String severity,
    boolean blocking,
    String sellerValue,
    String officialValue,
    String reasonCode,
    String message) {}
