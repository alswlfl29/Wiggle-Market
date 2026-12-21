package com.ssafy.market.auth.security;

public record AuthenticatedMember(long id, MemberRole role) {}
