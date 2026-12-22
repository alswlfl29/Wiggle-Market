package com.ssafy.market.auth.dto.request;

public record MemberSignupRequest(
    MemberSignupBasicRequest basic,
    String nickname,
    String regionCode,
    String regionLevel,
    Boolean termsAgreed,
    Boolean privacyAgreed) {}
