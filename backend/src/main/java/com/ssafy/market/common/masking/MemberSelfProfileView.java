package com.ssafy.market.common.masking;

import com.fasterxml.jackson.annotation.JsonProperty;

/** AUTH-07 본인 회원 프로필 응답 뷰. 연락처는 마스킹하고 내부 식별자(naver_subject)는 노출하지 않는다. */
public record MemberSelfProfileView(
    @JsonProperty("id") String id,
    @JsonProperty("role") String role,
    @JsonProperty("name") String name,
    @JsonProperty("email") String email,
    @JsonProperty("phone") String phone,
    @JsonProperty("nickname") String nickname,
    @JsonProperty("profile_image_url") String profileImageUrl,
    @JsonProperty("region") String region) {

  @Override
  public String toString() {
    return "MemberSelfProfileView{id="
        + id
        + ", role="
        + role
        + ", name="
        + PiiMasker.maskName(name)
        + ", email="
        + PiiMasker.maskEmail(email)
        + ", phone="
        + phone
        + ", nickname="
        + nickname
        + ", region="
        + region
        + "}";
  }
}
