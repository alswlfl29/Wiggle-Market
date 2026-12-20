package com.ssafy.market.common.masking;

import com.fasterxml.jackson.annotation.JsonProperty;

/** 구매자·비회원에게 공개되는 업체 스토어 프로필 뷰. 판매자 개인정보(실명·생년월일·주소)는 분리해 제외한다. */
public record PublicSellerProfileView(
    @JsonProperty("id") String id,
    @JsonProperty("display_name") String displayName,
    @JsonProperty("introduction") String introduction,
    @JsonProperty("customer_phone") String customerPhone,
    @JsonProperty("store_url") String storeUrl) {}
