package com.ssafy.market.auth.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ssafy.market.auth.error.AuthErrorCode;
import com.ssafy.market.auth.security.*;
import com.ssafy.market.auth.service.MemberProfileService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.masking.MemberSelfProfileView;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import jakarta.servlet.http.Cookie;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = {MemberMeController.class, LogoutController.class})
@Import({
  WebCommonConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class
})
class ProfileAndLogoutMockMvcTest {
  private static final String ORIGIN = "http://127.0.0.1:5173";
  @Autowired MockMvc mvc;
  @MockitoBean MemberProfileService profiles;
  @MockitoBean MemberJwtService jwt;
  @MockitoBean MemberRoleMapper roles;
  @MockitoBean SignedCsrfService csrf;

  private void session(String role) {
    when(jwt.verify("jwt")).thenReturn(7L);
    when(roles.findCurrentRole(7L)).thenReturn(Optional.of(role));
    when(csrf.verify("jwt", "csrf", "csrf")).thenReturn(true);
  }

  private MockHttpServletRequestBuilder profile(String json) {
    return patch("/api/v1/me/profile")
        .cookie(new Cookie("wm_auth", "jwt"), new Cookie("wm_csrf", "csrf"))
        .header(HttpHeaders.ORIGIN, ORIGIN)
        .header("X-CSRF-Token", "csrf")
        .contentType(MediaType.APPLICATION_JSON)
        .content(json);
  }

  @Test
  void profileUsesAuthenticatedIdentityAndReturnsUpdatedMaskedProfile() throws Exception {
    session("MEMBER");
    when(profiles.updateMyProfile(eq(7L), any()))
        .thenReturn(
            new MemberSelfProfileView(
                "7", "MEMBER", "김예시", "member@example.com", "010-****-5678", "새이름", null, "역삼동"));
    mvc.perform(
            profile(
                "{\"nickname\":\"새이름\",\"region_code\":\"1168010100\",\"region_level\":\"DONG\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("7"))
        .andExpect(jsonPath("$.data.nickname").value("새이름"))
        .andExpect(jsonPath("$.data.region").value("역삼동"))
        .andExpect(jsonPath("$.data.phone").value("010-****-5678"))
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    verify(profiles)
        .updateMyProfile(
            eq(7L),
            org.mockito.ArgumentMatchers.argThat(input ->
                input.nicknamePresent()
                    && "새이름".equals(input.getNickname())
                    && input.regionCodePresent()
                    && "1168010100".equals(input.getRegionCode())
                    && input.regionLevelPresent()
                    && "DONG".equals(input.getRegionLevel())));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "id",
        "member_id",
        "name",
        "email",
        "phone",
        "role",
        "naver_subject",
        "profile_image_url",
        "region_id",
        "nickname_present",
        "region_code_present",
        "region_level_present"
      })
  void rejectsImmutableFieldsAndTargetIdentity(String field) throws Exception {
    session("MEMBER");
    mvc.perform(profile("{\"nickname\":\"새이름\",\"" + field + "\":\"other\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"));
    verify(profiles, never()).updateMyProfile(eq(7L), any());
  }

  @Test
  void profileRejectsMissingAuthWrongRoleCsrfAndOrigin() throws Exception {
    mvc.perform(patch("/api/v1/me/profile").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnauthorized());
    for (String role : new String[] {"SELLER", "ADMIN"}) {
      session(role);
      mvc.perform(profile("{\"nickname\":\"새이름\"}")).andExpect(status().isForbidden());
    }
    session("MEMBER");
    mvc.perform(
            profile("{}")
                .with(request -> {
                  request.removeHeader(HttpHeaders.ORIGIN);
                  request.addHeader(HttpHeaders.ORIGIN, "https://evil.example");
                  return request;
                }))
        .andExpect(status().isForbidden());
    when(csrf.verify("jwt", "csrf", "csrf")).thenReturn(false);
    mvc.perform(profile("{}")).andExpect(status().isForbidden());
    verify(profiles, never()).updateMyProfile(eq(7L), any());
  }

  @Test
  void duplicateNicknameKeepsContractError() throws Exception {
    session("MEMBER");
    when(profiles.updateMyProfile(eq(7L), any()))
        .thenThrow(new ApiException(AuthErrorCode.DUPLICATE_NICKNAME));
    mvc.perform(profile("{\"nickname\":\"새이름\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("DUPLICATE_NICKNAME"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"wm_auth", "wm_signup"})
  void logoutExpiresAllCookiesAndNextRequestWithoutCookieIsUnauthenticated(String credential)
      throws Exception {
    when(csrf.verify("credential", "csrf", "csrf")).thenReturn(true);
    mvc.perform(
            post("/api/v1/auth/logout")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .cookie(new Cookie(credential, "credential"), new Cookie("wm_csrf", "csrf"))
                .header("X-CSRF-Token", "csrf"))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""))
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(
            header()
                .stringValues(
                    HttpHeaders.SET_COOKIE, hasItem(containsString("wm_auth=; Path=/; Max-Age=0"))))
        .andExpect(
            header()
                .stringValues(
                    HttpHeaders.SET_COOKIE,
                    hasItem(containsString("wm_signup=; Path=/; Max-Age=0"))))
        .andExpect(
            header()
                .stringValues(
                    HttpHeaders.SET_COOKIE,
                    hasItem(containsString("wm_csrf=; Path=/; Max-Age=0"))));
    mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
  }

  @Test
  void logoutWithoutCookiesIsIdempotentAndOriginAndCsrfRemainRequired() throws Exception {
    mvc.perform(post("/api/v1/auth/logout").header(HttpHeaders.ORIGIN, ORIGIN))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));
    mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isForbidden());
    mvc.perform(post("/api/v1/auth/logout").header(HttpHeaders.ORIGIN, "https://evil.example"))
        .andExpect(status().isForbidden());
    for (String cookie : new String[] {"wm_auth", "wm_signup"}) {
      mvc.perform(
              post("/api/v1/auth/logout")
                  .header(HttpHeaders.ORIGIN, ORIGIN)
                  .cookie(new Cookie(cookie, "credential")))
          .andExpect(status().isForbidden());
      mvc.perform(
              post("/api/v1/auth/logout")
                  .header(HttpHeaders.ORIGIN, ORIGIN)
                  .cookie(new Cookie(cookie, "a"), new Cookie(cookie, "b")))
          .andExpect(status().isForbidden());
    }
  }
}
