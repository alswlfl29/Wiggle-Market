package com.ssafy.market.auth.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.dto.response.AuthExchangeAuthenticatedResponse;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.auth.service.NaverAuthService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = NaverAuthController.class)
@Import({
  WebCommonConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class
})
class NaverAuthWebMvcContractTest {

  private static final String ORIGIN = "http://127.0.0.1:5173";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private NaverAuthService naverAuthService;
  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;

  @Test
  void apiV1PrefixRedirectsWithoutWrapperAndWrapsExchangeInDataMeta() throws Exception {
    when(naverAuthService.startAuthorize("MEMBER", "/me"))
        .thenReturn(
            new NaverAuthService.AuthorizeStartResult(
                URI.create("https://nid.naver.com/oauth2.0/authorize?state=s1"), "cookie-1", 600));
    mockMvc
        .perform(
            get("/api/v1/auth/naver/authorize").param("flow", "MEMBER").param("return_to", "/me"))
        .andExpect(status().isFound())
        .andExpect(
            header()
                .string(HttpHeaders.LOCATION, "https://nid.naver.com/oauth2.0/authorize?state=s1"))
        .andExpect(jsonPath("$").doesNotExist());

    AuthExchangeAuthenticatedResponse payload =
        new AuthExchangeAuthenticatedResponse(
            "AUTHENTICATED",
            "2026-12-21T18:00:00.000000Z",
            new MemberSelfProfileView(
                "42", "MEMBER", "홍길동", "hong@example.com", "010-****-5678", "꼬물이네", null, "역삼동"),
            "/me");
    when(naverAuthService.exchangeCode(anyString()))
        .thenReturn(
            new NaverAuthService.AuthExchangeOutcome.Authenticated(payload, "jwt", "csrf", 43200));

    mockMvc
        .perform(
            post("/api/v1/auth/exchange")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"exchange_code\":\"valid-code\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.mode").value("AUTHENTICATED"))
        .andExpect(jsonPath("$.data.member.id").value("42"))
        .andExpect(jsonPath("$.data.member.region").value("역삼동"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").isNotEmpty());

    mockMvc
        .perform(
            post("/api/v1/auth/exchange")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"exchange_code\":\"valid-code\",\"unexpected\":true}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"));
  }
}
