package com.ssafy.market.sale.dto.response;

public record CheckSourceResponse(
    String provider,
    String apiId,
    String endpoint,
    String displayName,
    String externalResultCode) {}
