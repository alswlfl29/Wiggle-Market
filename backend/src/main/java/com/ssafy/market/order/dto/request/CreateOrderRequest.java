package com.ssafy.market.order.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record CreateOrderRequest(
    @NotBlank(message = "주문 요청 식별자는 필수입니다.")
        @Pattern(
            regexp =
                "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$",
            message = "올바른 UUID 형식이어야 합니다.")
        String clientRequestId,
    @NotBlank(message = "재고 확보 ID는 필수입니다.")
        @Pattern(regexp = "^[1-9][0-9]*$", message = "양의 정수 재고 확보 ID를 입력해 주세요.")
        String reservationId,
    @NotBlank(message = "판매 ID는 필수입니다.")
        @Pattern(regexp = "^[1-9][0-9]*$", message = "양의 정수 판매 ID를 입력해 주세요.")
        String saleId,
    @NotNull(message = "수량은 필수입니다.")
        @Min(value = 1, message = "수량은 1 이상이어야 합니다.")
        @Max(value = 100, message = "수량은 100 이하여야 합니다.")
        Integer quantity,
    @NotNull(message = "배송지 정보는 필수입니다.") @Valid OrderAddressRequest address,
    @NotNull(message = "주문 동의는 필수입니다.") @AssertTrue(message = "주문 내용 확인 및 동의는 필수입니다.")
        Boolean orderAgreed) {}
