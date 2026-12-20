package com.ssafy.market.meta.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegionResolveRequest(
    @NotBlank(message = "지역 코드는 필수입니다.") @Size(max = 32, message = "지역 코드는 1자 이상 32자 이하로 입력해 주세요.")
        String regionCode,
    @NotBlank(message = "지역 단계는 필수입니다.")
        @Pattern(regexp = "^(SIGUNGU|DONG)$", message = "지역 단계는 SIGUNGU 또는 DONG만 허용됩니다.")
        String level) {}
