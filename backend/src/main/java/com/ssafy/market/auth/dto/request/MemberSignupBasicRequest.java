package com.ssafy.market.auth.dto.request;

public record MemberSignupBasicRequest(
    String name, String email, String phone, String profileImageUrl) {}
