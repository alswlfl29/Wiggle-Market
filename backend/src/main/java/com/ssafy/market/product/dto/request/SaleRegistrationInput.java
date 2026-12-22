package com.ssafy.market.product.dto.request;

public record SaleRegistrationInput(
    Long unitPrice,
    Integer supplyQuantity,
    Integer perMemberLimit,
    String startsAt,
    String endsAt,
    Long deliveryFee,
    String dispatchNotice) {}
