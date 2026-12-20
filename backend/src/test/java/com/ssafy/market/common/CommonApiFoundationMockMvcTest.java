package com.ssafy.market.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.response.ApiMeta;
import com.ssafy.market.common.response.ApiResponse;
import com.ssafy.market.common.web.RequestContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("bootstrap")
@Import(CommonApiFoundationMockMvcTest.TestEndpointsController.class)
@ExtendWith(OutputCaptureExtension.class)
class CommonApiFoundationMockMvcTest {

  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";

  @Autowired MockMvc mockMvc;

  @Test
  void wrapsSuccessJsonWithRequestIdAndUtcServerTime() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/test/item")
                .header(RequestContext.REQUEST_ID_HEADER, "req-trace-001")
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(header().string(RequestContext.REQUEST_ID_HEADER, "req-trace-001"))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.data.id").value("101"))
        .andExpect(jsonPath("$.data.title").value("유모차"))
        .andExpect(jsonPath("$.meta.request_id").value("req-trace-001"))
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void doesNotDoubleWrapExplicitApiResponseAndReplacesUnsafeRequestId() throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/api/v1/test/explicit")
                    .header(RequestContext.REQUEST_ID_HEADER, "bad id\r\ninjected")
                    .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value("202"))
            .andExpect(jsonPath("$.data.data").doesNotExist())
            .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)))
            .andReturn();

    String responseRequestId = result.getResponse().getHeader(RequestContext.REQUEST_ID_HEADER);
    assertThat(responseRequestId).isNotBlank().doesNotContain("bad id");
  }

  @Test
  void returnsFieldErrorsWithoutLeakingSensitiveInput(CapturedOutput output) throws Exception {
    String body =
        """
        {
          "nickname": "   ",
          "contact_email": "not-an-email",
          "quantity": 0,
          "road_address": "서울특별시 강남구 테헤란로 123 101호"
        }
        """;

    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/test/validate")
                    .header(RequestContext.REQUEST_ID_HEADER, "req-val-001")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer secret-user-token-999")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isBadRequest())
            .andExpect(header().string(RequestContext.REQUEST_ID_HEADER, "req-val-001"))
            .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
            .andExpect(jsonPath("$.error.action").value("EDIT_INPUT"))
            .andExpect(jsonPath("$.error.fields[*].field", hasItem("nickname")))
            .andExpect(jsonPath("$.error.fields[*].field", hasItem("contact_email")))
            .andExpect(jsonPath("$.error.fields[*].field", hasItem("quantity")))
            .andExpect(jsonPath("$.error.context").isMap())
            .andExpect(jsonPath("$.meta.request_id").value("req-val-001"))
            .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)))
            .andReturn();

    String responseBody = result.getResponse().getContentAsString();
    assertThat(responseBody)
        .doesNotContain("secret-user-token-999")
        .doesNotContain("테헤란로 123")
        .doesNotContain("not-an-email");
    assertThat(output.getAll())
        .doesNotContain("secret-user-token-999")
        .doesNotContain("테헤란로 123")
        .doesNotContain("\tat ");
  }

  @Test
  void rejectsUnknownFieldWithUnknownFieldCode() throws Exception {
    String body =
        """
        {
          "nickname": "꼬물맘",
          "contact_email": "mom@example.com",
          "quantity": 1,
          "road_address": "서울특별시 서초구 서초대로 1",
          "is_admin": true
        }
        """;

    mockMvc
        .perform(
            post("/api/v1/test/validate").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"))
        .andExpect(jsonPath("$.error.action").value("EDIT_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("is_admin"))
        .andExpect(jsonPath("$.error.fields[0].code").value("UNKNOWN_FIELD"));
  }

  @Test
  void handlesQueryParamMismatchAndApiException() throws Exception {
    mockMvc
        .perform(get("/api/v1/test/param").param("page", "not-a-number"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("page"))
        .andExpect(jsonPath("$.error.fields[0].code").value("INVALID_FORMAT"));

    mockMvc
        .perform(get("/api/v1/test/conflict"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("STATE_CONFLICT"))
        .andExpect(jsonPath("$.error.action").value("RELOAD"))
        .andExpect(jsonPath("$.error.fields").isEmpty())
        .andExpect(jsonPath("$.error.context.current_status").value("COMPLETED"));

    mockMvc
        .perform(get("/api/v1/test/non-existent"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"))
        .andExpect(jsonPath("$.error.action").value("RELOAD"))
        .andExpect(jsonPath("$.error.fields").isEmpty())
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void masksSensitiveDataAndHidesStackTraceOnInternalError(CapturedOutput output) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                get("/api/v1/test/internal-error")
                    .header(RequestContext.REQUEST_ID_HEADER, "req-err-500"))
            .andExpect(status().isInternalServerError())
            .andExpect(header().string(RequestContext.REQUEST_ID_HEADER, "req-err-500"))
            .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
            .andExpect(jsonPath("$.error.action").value("RELOAD"))
            .andExpect(jsonPath("$.error.fields").isEmpty())
            .andExpect(jsonPath("$.error.context").isMap())
            .andExpect(jsonPath("$.meta.request_id").value("req-err-500"))
            .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)))
            .andReturn();

    String responseBody = result.getResponse().getContentAsString();
    assertThat(responseBody)
        .doesNotContain("super-secret-jwt-token")
        .doesNotContain("테헤란로 456")
        .doesNotContain("SELECT ")
        .doesNotContain("RuntimeException")
        .doesNotContain("at com.ssafy");

    String logs = output.getAll();
    assertThat(logs)
        .contains("req-err-500")
        .doesNotContain("super-secret-jwt-token")
        .doesNotContain("테헤란로 456")
        .doesNotContain("\tat ");
  }

  @Test
  void leavesNoContentRedirectsAndBinaryUnwrapped() throws Exception {
    mockMvc
        .perform(delete("/api/v1/test/no-content"))
        .andExpect(status().isNoContent())
        .andExpect(header().exists(RequestContext.REQUEST_ID_HEADER))
        .andExpect(content().string(""));

    mockMvc
        .perform(get("/api/v1/test/redirect-302"))
        .andExpect(status().isFound())
        .andExpect(
            header().string(HttpHeaders.LOCATION, "https://nid.naver.com/oauth2.0/authorize"))
        .andExpect(content().string(""));

    mockMvc
        .perform(get("/api/v1/test/redirect-303"))
        .andExpect(status().isSeeOther())
        .andExpect(header().string(HttpHeaders.LOCATION, "/auth/callback?code=temp"))
        .andExpect(content().string(""));

    byte[] expectedBytes = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47};
    mockMvc
        .perform(get("/api/v1/test/binary"))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.IMAGE_PNG))
        .andExpect(content().bytes(expectedBytes));
  }

  @RestController
  @RequestMapping("/api/v1/test")
  static class TestEndpointsController {

    private final Clock clock;

    TestEndpointsController(Clock clock) {
      this.clock = clock;
    }

    @GetMapping("/item")
    SampleItem item() {
      return new SampleItem("101", "유모차");
    }

    @GetMapping("/explicit")
    ApiResponse<SampleItem> explicit(HttpServletRequest request) {
      return ApiResponse.of(new SampleItem("202", "아기띠"), ApiMeta.from(request, clock));
    }

    @PostMapping("/validate")
    SampleItem validate(@Valid @RequestBody ValidationPayload payload) {
      return new SampleItem("303", payload.nickname());
    }

    @GetMapping("/param")
    Map<String, Integer> param(@RequestParam int page) {
      return Map.of("page", page);
    }

    @GetMapping("/conflict")
    SampleItem conflict() {
      throw new ApiException(
          CommonErrorCode.STATE_CONFLICT,
          "이미 완료된 거래입니다.",
          List.of(),
          ErrorAction.RELOAD,
          Map.of("current_status", "COMPLETED"));
    }

    @GetMapping("/internal-error")
    SampleItem internalError() {
      throw new RuntimeException(
          "SQL failure with Bearer super-secret-jwt-token at 서울특별시 강남구 테헤란로 456 202호");
    }

    @DeleteMapping("/no-content")
    ResponseEntity<Void> noContent() {
      return ResponseEntity.noContent().build();
    }

    @GetMapping("/redirect-302")
    ResponseEntity<Void> redirect302() {
      return ResponseEntity.status(HttpStatus.FOUND)
          .location(URI.create("https://nid.naver.com/oauth2.0/authorize"))
          .build();
    }

    @GetMapping("/redirect-303")
    ResponseEntity<Void> redirect303() {
      return ResponseEntity.status(HttpStatus.SEE_OTHER)
          .location(URI.create("/auth/callback?code=temp"))
          .build();
    }

    @GetMapping(value = "/binary", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> binary() {
      return ResponseEntity.ok()
          .contentType(MediaType.IMAGE_PNG)
          .body(new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47});
    }
  }

  record SampleItem(String id, String title) {}

  record ValidationPayload(
      @NotBlank(message = "닉네임을 입력해 주세요.") String nickname,
      @JsonProperty("contact_email") @Email(message = "이메일 형식이 올바르지 않습니다.") String contactEmail,
      @Min(value = 1, message = "수량은 1 이상이어야 합니다.") int quantity,
      @JsonProperty("road_address") String roadAddress) {}
}
