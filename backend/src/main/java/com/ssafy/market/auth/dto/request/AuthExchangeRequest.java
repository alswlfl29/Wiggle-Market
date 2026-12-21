package com.ssafy.market.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AuthExchangeRequest(
    @NotBlank(message = "교환 코드를 입력해 주세요.") @Size(max = 256, message = "교환 코드 형식이 올바르지 않습니다.")
        String exchangeCode) {

  @Override
  public String toString() {
    return "AuthExchangeRequest{exchangeCode=[REDACTED]}";
  }
}
