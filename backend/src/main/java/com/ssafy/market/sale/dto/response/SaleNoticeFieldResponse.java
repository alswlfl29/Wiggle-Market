package com.ssafy.market.sale.dto.response;

public record SaleNoticeFieldResponse(
    String fieldKey, String label, String value, String sourceField) {}
