package com.ssafy.market.product.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.product.dto.response.CertificationOfficialRecordResponse;
import com.ssafy.market.product.dto.response.ProductCertificationCheckResponse;
import com.ssafy.market.product.dto.response.ProductCheckAssessmentResponse;
import com.ssafy.market.product.dto.response.ProductCheckInputsResponse;
import com.ssafy.market.product.dto.response.ProductCheckSourceResponse;
import com.ssafy.market.product.dto.response.ProductRecallCheckResponse;
import com.ssafy.market.product.dto.response.ProductRecallScopeCheckResponse;
import com.ssafy.market.product.external.SafetyKoreaQueryCondition;
import com.ssafy.market.product.service.ProductCheckService;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = ProductCheckController.class)
@Import({
  WebCommonConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  MemberJwtService.class,
  SignedCsrfService.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class
})
@TestPropertySource(
    properties = {
      "app.security.jwt.signing-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "app.security.allowed-origins=http://127.0.0.1:5173"
    })
class ProductCheckControllerMockMvcTest {

  private static final String ORIGIN = "http://127.0.0.1:5173";
  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";

  @Autowired private MockMvc mockMvc;
  @Autowired private MemberJwtService jwtService;
  @Autowired private SignedCsrfService csrfService;

  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private ProductCheckService productCheckService;

  @Test
  void returns200CheckAssessmentForSeller() throws Exception {
    String token = jwtService.issue(21L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(21L)).thenReturn(Optional.of("SELLER"));

    String ts = "2026-12-21T01:00:00.000000Z";
    ProductCheckAssessmentResponse response =
        new ProductCheckAssessmentResponse(
            new ProductCheckInputsResponse(
                "11",
                "아기 블록 기본 세트",
                "BB-001",
                null,
                "꼬물완구",
                "SAFETY_CONFIRMATION",
                "CB061R0000-6001"),
            List.of(
                new ProductCertificationCheckResponse(
                    "CERTIFICATION",
                    "SUCCESS",
                    "MATCH",
                    ts,
                    false,
                    new ProductCheckSourceResponse(
                        "SAFETY_KOREA",
                        "SAFETY-01",
                        "/openapi/api/cert/certificationDetail.json",
                        "국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세",
                        List.of(new SafetyKoreaQueryCondition("certNum", "CB061R0000-6001")),
                        "2000"),
                    List.of(
                        new CertificationOfficialRecordResponse(
                            "1001",
                            "CB061R0000-6001",
                            null,
                            "어린이제품 특별법 대상>안전확인 대상",
                            "적합",
                            "VALID",
                            "KCL",
                            "2025-01-15",
                            "2025-01-16",
                            "아기 블록 기본 세트",
                            null,
                            "BB-001",
                            List.of(),
                            "완구",
                            "제조",
                            "꼬물완구",
                            "대한민국",
                            null,
                            List.of())),
                    List.of()),
                new ProductRecallCheckResponse(
                    "RECALL",
                    "EMPTY",
                    "NOT_APPLICABLE",
                    ts,
                    false,
                    new ProductRecallScopeCheckResponse<>(
                        "EMPTY", "NOT_APPLICABLE", false, ts, null, List.of(), List.of()),
                    new ProductRecallScopeCheckResponse<>(
                        "EMPTY", "NOT_APPLICABLE", false, ts, null, List.of(), List.of()))),
            true,
            List.of(),
            List.of("등록 가능한 검사 결과입니다. 조회 시점 이후의 변경 가능성을 확인해 주세요."));
    when(productCheckService.assess(any())).thenReturn(response);

    mockMvc
        .perform(
            post("/api/v1/seller/product-checks")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "category_id": "11",
                      "name": "아기 블록 기본 세트",
                      "model_name": "BB-001",
                      "manufacturer": "꼬물완구",
                      "certification_type": "SAFETY_CONFIRMATION",
                      "certification_number": "CB061R0000-6001"
                    }
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.inputs.category_id").value("11"))
        .andExpect(jsonPath("$.data.checks[0].check_kind").value("CERTIFICATION"))
        .andExpect(jsonPath("$.data.checks[0].result_status").value("SUCCESS"))
        .andExpect(jsonPath("$.data.checks[0].match_status").value("MATCH"))
        .andExpect(jsonPath("$.data.checks[0].restriction_found").value(false))
        .andExpect(jsonPath("$.data.checks[0].source.api_id").value("SAFETY-01"))
        .andExpect(jsonPath("$.data.checks[1].check_kind").value("RECALL"))
        .andExpect(jsonPath("$.data.checks[1].result_status").value("EMPTY"))
        .andExpect(jsonPath("$.data.checks[1].domestic.result_status").value("EMPTY"))
        .andExpect(jsonPath("$.data.checks[1].foreign.result_status").value("EMPTY"))
        .andExpect(jsonPath("$.data.registration_allowed").value(true))
        .andExpect(jsonPath("$.meta.server_time", matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void rejectsMemberRoleWith403AndUnauthenticatedWith401() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/seller/product-checks")
                .header("Origin", ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    String token = jwtService.issue(7L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    mockMvc
        .perform(
            post("/api/v1/seller/product-checks")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  }

  @Test
  void rejectsUnknownFieldWith400AndCategoryPolicyInvalidWith422() throws Exception {
    String token = jwtService.issue(21L);
    String csrf = csrfService.issue(token);
    when(memberRoleMapper.findCurrentRole(21L)).thenReturn(Optional.of("SELLER"));

    mockMvc
        .perform(
            post("/api/v1/seller/product-checks")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "category_id": "11",
                      "registration_allowed": true
                    }
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"));

    when(productCheckService.assess(any()))
        .thenThrow(new ApiException(MetaErrorCode.CATEGORY_POLICY_INVALID, "품목 정책 오류"));

    mockMvc
        .perform(
            post("/api/v1/seller/product-checks")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf)
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "category_id": "11",
                      "name": "상품",
                      "model_name": "M1",
                      "certification_type": "SAFETY_CONFIRMATION",
                      "certification_number": "CB01"
                    }
                    """))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.error.code").value("CATEGORY_POLICY_INVALID"));
  }
}
