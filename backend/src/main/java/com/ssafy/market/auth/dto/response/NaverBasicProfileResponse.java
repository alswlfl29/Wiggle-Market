package com.ssafy.market.auth.dto.response;

import com.ssafy.market.common.masking.PiiMasker;

public record NaverBasicProfileResponse(
    String name, String email, String phone, String profileImageUrl) {

  @Override
  public String toString() {
    return "NaverBasicProfileResponse{name="
        + PiiMasker.maskName(name)
        + ", email="
        + PiiMasker.maskEmail(email)
        + ", phone="
        + PiiMasker.maskPhone(phone)
        + ", hasProfileImage="
        + (profileImageUrl != null)
        + "}";
  }
}
