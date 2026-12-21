package com.ssafy.market.order.dto.request;

import com.ssafy.market.common.masking.PiiMasker;
import jakarta.validation.constraints.NotBlank;

public record OrderAddressRequest(
    @NotBlank(message = "수령인 이름은 필수입니다.") String recipientName,
    @NotBlank(message = "연락처는 필수입니다.") String phone,
    @NotBlank(message = "우편번호는 필수입니다.") String postalCode,
    @NotBlank(message = "도로명 주소는 필수입니다.") String roadAddress,
    String detailAddress,
    String deliveryRequest) {

  @Override
  public String toString() {
    return "OrderAddressRequest{recipientName="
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
