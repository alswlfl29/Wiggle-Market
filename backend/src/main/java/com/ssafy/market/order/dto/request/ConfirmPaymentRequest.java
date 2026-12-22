package com.ssafy.market.order.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ConfirmPaymentRequest(
    @NotBlank(message = "주문 번호는 필수입니다.")
        @Size(min = 1, max = 64, message = "주문 번호는 1자 이상 64자 이하여야 합니다.")
        String orderNumber,
    @NotBlank(message = "결제 키는 필수입니다.")
        @Size(min = 1, max = 512, message = "결제 키는 1자 이상 512자 이하여야 합니다.")
        String paymentKey,
    @NotNull(message = "결제 금액은 필수입니다.")
        @Min(value = 1, message = "결제 금액은 1원 이상이어야 합니다.")
        @Max(value = 10_000_000L, message = "결제 금액은 10,000,000원 이하여야 합니다.")
        Long amount) {

  @Override
  public String toString() {
    return "ConfirmPaymentRequest{orderNumber='" + orderNumber + "', amount=" + amount + "}";
  }
}
