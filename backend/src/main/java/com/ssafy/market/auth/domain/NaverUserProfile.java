package com.ssafy.market.auth.domain;

import com.ssafy.market.common.masking.PiiMasker;

public record NaverUserProfile(
    String subject, String name, String email, String phone, String profileImageUrl) {

  @Override
  public String toString() {
    return "NaverUserProfile{subject=[REDACTED], name="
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
