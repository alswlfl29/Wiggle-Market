package com.ssafy.market.auth.domain;

public record AuthMemberRecord(
    long id,
    String roleCode,
    String name,
    String email,
    String phone,
    String nickname,
    String profileImageUrl,
    String region) {}
