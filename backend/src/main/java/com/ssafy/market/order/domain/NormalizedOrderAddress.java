package com.ssafy.market.order.domain;

import com.ssafy.market.common.masking.PiiMasker;

public record NormalizedOrderAddress(
    String recipientName,
    String phone,
    String postalCode,
    String roadAddress,
    String detailAddress,
    String deliveryRequest) {

  @Override
  public String toString() {
    return "NormalizedOrderAddress{recipientName="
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
