package com.ssafy.market.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SensitiveDataMaskerTest {

  @Test
  void masksTokensSecretsAndPersonalInformation() {
    String raw =
        "Authorization: Bearer abc.def.ghi "
            + "jwt=eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NSJ9.signature123 "
            + "{\"password\":\"mySecret123!\",\"road_address\":\"서울특별시 강남구 테헤란로 123\","
            + "\"phone\":\"010-1234-5678\",\"email\":\"parent@example.com\"} "
            + "배송지 경기도 성남시 분당구 판교역로 235 101호 연락처 010-9876-5432";

    String masked = SensitiveDataMasker.mask(raw);

    assertThat(masked)
        .doesNotContain("abc.def.ghi")
        .doesNotContain("eyJhbGciOiJIUzI1NiJ9")
        .doesNotContain("mySecret123!")
        .doesNotContain("테헤란로 123")
        .doesNotContain("판교역로 235")
        .doesNotContain("010-1234-5678")
        .doesNotContain("010-9876-5432")
        .doesNotContain("parent@example.com")
        .contains("Bearer [REDACTED]")
        .contains("[REDACTED]");
  }

  @Test
  void preservesSafeDiagnosticText() {
    String safe = "API client error: requestId=req-12345, status=400, code=INVALID_INPUT";

    assertThat(SensitiveDataMasker.mask(safe)).isEqualTo(safe);
  }
}
