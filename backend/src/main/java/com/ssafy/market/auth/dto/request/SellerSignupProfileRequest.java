package com.ssafy.market.auth.dto.request;

public record SellerSignupProfileRequest(
    String legalName,
    String birthDate,
    String displayName,
    String storeUrl,
    String introduction,
    String customerPhone,
    String postalCode,
    String roadAddress,
    String detailAddress,
    String regionCode,
    String regionLevel) {}
