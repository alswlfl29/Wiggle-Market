package com.ssafy.market.auth.dto.response;

import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.masking.SellerSelfProfileView;

public record SellerSignupResponse(
    String expiresAt,
    MemberSelfProfileView member,
    SellerSelfProfileView seller,
    String returnTo) {}
