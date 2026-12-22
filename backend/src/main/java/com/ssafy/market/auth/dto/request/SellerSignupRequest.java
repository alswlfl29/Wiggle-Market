package com.ssafy.market.auth.dto.request;

public record SellerSignupRequest(
    MemberSignupBasicRequest basic,
    SellerSignupProfileRequest seller,
    Boolean termsAgreed,
    Boolean privacyAgreed) {}
