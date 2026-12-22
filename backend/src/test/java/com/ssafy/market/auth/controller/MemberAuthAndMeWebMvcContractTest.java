package com.ssafy.market.auth.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.dto.response.MemberSignupResponse;
import com.ssafy.market.auth.security.InvalidMemberTokenException;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.auth.service.MemberProfileService;
import com.ssafy.market.auth.service.MemberSignupService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import jakarta.servlet.http.Cookie;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {MemberSignupController.class, MemberMeController.class})
@Import({
  WebCommonConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class
})
class MemberAuthAndMeWebMvcContractTest {

  private static final String ORIGIN = "http://127.0.0.1:5173";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private MemberSignupService memberSignupService;
  @MockitoBean private MemberProfileService memberProfileService;
  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;

  @Test
  void memberSignupIssuesAuthCookiesAndReturns201WrappedProfileWithoutTokensInBody()
      throws Exception {
    when(signedCsrfService.verify("ticket-1", "csrf-signup", "csrf-signup")).thenReturn(true);
    MemberSignupResponse body =
        new MemberSignupResponse(
            "2026-12-22T13:00:00.000000Z",
            new MemberSelfProfileView(
                "7", "MEMBER", "김예시", "member@example.com", "010-****-5678", "육아친구", null, "역삼동"),
            "/me");
    when(memberSignupService.signupMember(eq("ticket-1"), any()))
        .thenReturn(
            new MemberSignupService.MemberSignupOutcome(body, "jwt-new", "csrf-new", 43200L));

    mockMvc
        .perform(
            post("/api/v1/auth/signups/member")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header("X-CSRF-Token", "csrf-signup")
                .cookie(new Cookie("wm_signup", "ticket-1"), new Cookie("wm_csrf", "csrf-signup"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(validSignupJson()))
        .andExpect(status().isCreated())
        .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/me"))
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(
            header()
                .stringValues(HttpHeaders.SET_COOKIE, hasItem(containsString("wm_auth=jwt-new"))))
        .andExpect(
            header()
                .stringValues(
                    HttpHeaders.SET_COOKIE,
                    hasItem(containsString("wm_signup=; Path=/; Max-Age=0"))))
        .andExpect(
            header()
                .stringValues(HttpHeaders.SET_COOKIE, hasItem(containsString("wm_csrf=csrf-new"))))
        .andExpect(jsonPath("$.data.expires_at").value("2026-12-22T13:00:00.000000Z"))
        .andExpect(jsonPath("$.data.return_to").value("/me"))
        .andExpect(jsonPath("$.data.member.id").value("7"))
        .andExpect(jsonPath("$.data.member.phone").value("010-****-5678"))
        .andExpect(jsonPath("$.data.member.region").value("역삼동"))
        .andExpect(jsonPath("$.data.access_token").doesNotExist())
        .andExpect(jsonPath("$.data.token_type").doesNotExist())
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").isNotEmpty());
  }

  @Test
  void memberSignupEnforcesOriginCookieCsrfAndUnknownField() throws Exception {
    // Disallowed origin -> 403 FORBIDDEN
    mockMvc
        .perform(
            post("/api/v1/auth/signups/member")
                .header(HttpHeaders.ORIGIN, "https://evil.example")
                .contentType(MediaType.APPLICATION_JSON)
                .content(validSignupJson()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    // Missing wm_signup cookie -> 401 SIGNUP_TICKET_EXPIRED
    mockMvc
        .perform(
            post("/api/v1/auth/signups/member")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validSignupJson()))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("SIGNUP_TICKET_EXPIRED"));

    // Invalid CSRF -> 403 FORBIDDEN
    when(signedCsrfService.verify("ticket-1", "csrf-a", "csrf-b")).thenReturn(false);
    mockMvc
        .perform(
            post("/api/v1/auth/signups/member")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header("X-CSRF-Token", "csrf-b")
                .cookie(new Cookie("wm_signup", "ticket-1"), new Cookie("wm_csrf", "csrf-a"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(validSignupJson()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    // Unknown field (e.g. legacy signup_ticket in JSON body) -> 400 UNKNOWN_FIELD
    mockMvc
        .perform(
            post("/api/v1/auth/signups/member")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header("X-CSRF-Token", "csrf-signup")
                .cookie(new Cookie("wm_signup", "ticket-1"), new Cookie("wm_csrf", "csrf-signup"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"signup_ticket\":\"legacy\",\"nickname\":\"육아친구\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"));
  }

  @Test
  void getMeReturnsCurrentProfileForAuthenticatedMemberAndRejectsMissingOrExpiredToken()
      throws Exception {
    when(memberJwtService.verify("valid-jwt")).thenReturn(7L);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("ADMIN"));
    when(memberProfileService.getMyProfile(7L))
        .thenReturn(
            new MemberSelfProfileView(
                "7", "ADMIN", "관리자", "admin@example.com", "010-****-1111", "운영자", null, "역삼동"));

    mockMvc
        .perform(get("/api/v1/me").cookie(new Cookie("wm_auth", "valid-jwt")))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.data.id").value("7"))
        .andExpect(jsonPath("$.data.role").value("ADMIN"))
        .andExpect(jsonPath("$.data.phone").value("010-****-1111"))
        .andExpect(jsonPath("$.data.region").value("역삼동"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty());

    // Missing cookie -> 401 UNAUTHENTICATED
    mockMvc
        .perform(get("/api/v1/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    // Expired token -> 401 TOKEN_EXPIRED
    when(memberJwtService.verify("expired-jwt")).thenThrow(new InvalidMemberTokenException(true));
    mockMvc
        .perform(get("/api/v1/me").cookie(new Cookie("wm_auth", "expired-jwt")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("TOKEN_EXPIRED"));
  }

  private String validSignupJson() {
    return """
    {
      "basic": {
        "name": "김예시",
        "email": "member@example.com",
        "phone": "01012345678"
      },
      "nickname": "육아친구",
      "region_code": "1168010100",
      "region_level": "DONG",
      "terms_agreed": true,
      "privacy_agreed": true
    }
    """;
  }
}
