package com.ssafy.market.order.dto.request;

import jakarta.validation.constraints.Size;

public record PaymentInterruptionRequest(
    @Size(max = 100, message = "결제사 오류 코드는 100자 이하로 입력해 주세요.") String providerCode) {}
