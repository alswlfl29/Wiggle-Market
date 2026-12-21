package com.ssafy.market.auth.dto.response;

import com.ssafy.market.common.masking.MemberSelfProfileView;

public record AuthExchangeAuthenticatedResponse(
    String mode, String expiresAt, MemberSelfProfileView member, String returnTo) {}
