package com.ssafy.market.common.masking;

import com.fasterxml.jackson.annotation.JsonProperty;

/** G03D·ADMIN-06 관리자 업체 등록정보 조회 뷰. 생년월일·주소 원문과 주문·결제 정보는 노출하지 않는다. */
public record AdminSellerProfileView(
    @JsonProperty("id") String id,
    @JsonProperty("display_name") String displayName,
    @JsonProperty("legal_name_masked") String legalNameMasked,
    @JsonProperty("birth_date_masked") String birthDateMasked,
    @JsonProperty("postal_code") String postalCode,
    @JsonProperty("road_address_masked") String roadAddressMasked,
    @JsonProperty("detail_address_masked") String detailAddressMasked,
    @JsonProperty("customer_phone") String customerPhone,
    @JsonProperty("store_url") String storeUrl,
    @JsonProperty("created_at") String createdAt,
    @JsonProperty("updated_at") String updatedAt) {}
