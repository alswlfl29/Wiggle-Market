package com.ssafy.market.common.masking;

import com.fasterxml.jackson.annotation.JsonProperty;

/** SELLER-01 업체 본인 프로필 조회 뷰. 생년월일 원문은 반환하지 않고 마스킹 값만 제공한다. */
public record SellerSelfProfileView(
    @JsonProperty("id") String id,
    @JsonProperty("display_name") String displayName,
    @JsonProperty("introduction") String introduction,
    @JsonProperty("customer_phone") String customerPhone,
    @JsonProperty("store_url") String storeUrl,
    @JsonProperty("legal_name") String legalName,
    @JsonProperty("birth_date_masked") String birthDateMasked,
    @JsonProperty("postal_code") String postalCode,
    @JsonProperty("road_address") String roadAddress,
    @JsonProperty("detail_address") String detailAddress,
    @JsonProperty("created_at") String createdAt,
    @JsonProperty("updated_at") String updatedAt) {

  @Override
  public String toString() {
    return "SellerSelfProfileView{id="
        + id
        + ", displayName="
        + displayName
        + ", legalName="
        + PiiMasker.maskName(legalName)
        + ", birthDateMasked="
        + birthDateMasked
        + ", postalCode=[REDACTED]"
        + ", roadAddress="
        + PiiMasker.maskRoadAddress(roadAddress)
        + ", detailAddress="
        + PiiMasker.maskDetailAddress(detailAddress)
        + "}";
  }
}
