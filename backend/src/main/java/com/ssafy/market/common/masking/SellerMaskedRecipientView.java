package com.ssafy.market.common.masking;

import com.fasterxml.jackson.annotation.JsonProperty;

/** PRODUCT-07 판매업체 주문 조회용 마스킹 수령정보 뷰. 원문 주소·연락처·우편번호·배송요청사항은 포함하지 않는다. */
public record SellerMaskedRecipientView(
    @JsonProperty("name") String name,
    @JsonProperty("phone") String phone,
    @JsonProperty("region_path") String regionPath,
    @JsonProperty("road_address_masked") String roadAddressMasked,
    @JsonProperty("detail_address_masked") String detailAddressMasked) {}
