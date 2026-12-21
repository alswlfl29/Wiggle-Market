package com.ssafy.market.common.masking;

import com.fasterxml.jackson.annotation.JsonProperty;

/** ORDER-04 구매자 본인 주문 상세용 배송지 원문 뷰. 로깅 시 원문 유출을 막기 위해 toString()은 마스킹한다. */
public record BuyerOrderAddressView(
    @JsonProperty("recipient_name") String recipientName,
    @JsonProperty("phone") String phone,
    @JsonProperty("postal_code") String postalCode,
    @JsonProperty("road_address") String roadAddress,
    @JsonProperty("detail_address") String detailAddress,
    @JsonProperty("delivery_request") String deliveryRequest) {

  @Override
  public String toString() {
    return "BuyerOrderAddressView{recipientName="
        + PiiMasker.maskName(recipientName)
        + ", phone="
        + PiiMasker.maskPhone(phone)
        + ", postalCode=[REDACTED]"
        + ", roadAddress="
        + PiiMasker.maskRoadAddress(roadAddress)
        + ", detailAddress="
        + PiiMasker.maskDetailAddress(detailAddress)
        + ", deliveryRequest="
        + (deliveryRequest == null ? "null" : "[REDACTED]")
        + "}";
  }
}
