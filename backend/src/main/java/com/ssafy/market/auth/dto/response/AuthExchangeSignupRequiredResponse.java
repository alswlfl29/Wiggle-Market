package com.ssafy.market.auth.dto.response;

import java.util.List;

public record AuthExchangeSignupRequiredResponse(
    String mode,
    String expiresAt,
    String flow,
    NaverBasicProfileResponse basic,
    List<String> missingFields,
    String returnTo) {}
