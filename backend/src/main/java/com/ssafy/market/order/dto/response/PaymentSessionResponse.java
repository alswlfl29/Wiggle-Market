package com.ssafy.market.order.dto.response;

public record PaymentSessionResponse(
    String orderId,
    String orderNumber,
    String orderName,
    long amount,
    String currency,
    String provider,
    String successPath,
    String failPath,
    String expiresAt) {}
