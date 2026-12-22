package com.ssafy.market.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.dto.request.SellerProfileUpdateRequest;
import com.ssafy.market.auth.security.InvalidMemberTokenException;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.auth.service.SellerProfileService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.masking.SellerSelfProfileView;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import jakarta.servlet.http.Cookie;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = SellerProfileController.class)
@Import({
  WebCommonConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class
})
class SellerProfileControllerMockMvcTest {

  private static final String ORIGIN = "http://127.0.0.1:5173";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private SellerProfileService sellerProfileService;
  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;

  @Test
  void getSellerProfileReturns200WithNoStoreAndMaskedBirthDate() throws Exception {
    when(memberJwtService.verify("seller-jwt")).thenReturn(20L);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));
    when(sellerProfileService.getMyProfile(20L)).thenReturn(sampleProfileView());

    mockMvc
        .perform(get("/api/v1/seller/profile").cookie(new Cookie("wm_auth", "seller-jwt")))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.data.id").value("20"))
        .andExpect(jsonPath("$.data.display_name").value("꼬물 장난감 상점"))
        .andExpect(jsonPath("$.data.birth_date_masked").value("1990-**-**"))
        .andExpect(jsonPath("$.data.birth_date").doesNotExist())
        .andExpect(jsonPath("$.data.road_address").value("서울특별시 강남구 테헤란로 100"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").isNotEmpty());
  }

  @Test
  void getSellerProfileEnforcesAuthAndSellerRole() throws Exception {
    mockMvc
        .perform(get("/api/v1/seller/profile"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    when(memberJwtService.verify("expired-jwt")).thenThrow(new InvalidMemberTokenException(true));
    mockMvc
        .perform(get("/api/v1/seller/profile").cookie(new Cookie("wm_auth", "expired-jwt")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("TOKEN_EXPIRED"));

    when(memberJwtService.verify("member-jwt")).thenReturn(7L);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));
    mockMvc
        .perform(get("/api/v1/seller/profile").cookie(new Cookie("wm_auth", "member-jwt")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    when(memberJwtService.verify("admin-jwt")).thenReturn(1L);
    when(memberRoleMapper.findCurrentRole(1L)).thenReturn(Optional.of("ADMIN"));
    mockMvc
        .perform(get("/api/v1/seller/profile").cookie(new Cookie("wm_auth", "admin-jwt")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  }

  @Test
  void patchSellerProfileDistinguishesOmittedAndExplicitNullFields() throws Exception {
    when(memberJwtService.verify("seller-jwt")).thenReturn(20L);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));
    when(signedCsrfService.verify("seller-jwt", "csrf-ok", "csrf-ok")).thenReturn(true);
    when(sellerProfileService.updateMyProfile(eq(20L), any(SellerProfileUpdateRequest.class)))
        .thenReturn(sampleProfileView());

    mockMvc
        .perform(
            patch("/api/v1/seller/profile")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "seller-jwt"), new Cookie("wm_csrf", "csrf-ok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"display_name\":\"새 스토어\",\"birth_date\":null}"))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
        .andExpect(jsonPath("$.data.id").value("20"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty());

    ArgumentCaptor<SellerProfileUpdateRequest> captor =
        ArgumentCaptor.forClass(SellerProfileUpdateRequest.class);
    verify(sellerProfileService).updateMyProfile(eq(20L), captor.capture());
    SellerProfileUpdateRequest captured = captor.getValue();
    assertThat(captured.isDisplayNamePresent()).isTrue();
    assertThat(captured.getDisplayName()).isEqualTo("새 스토어");
    assertThat(captured.isBirthDatePresent()).isTrue();
    assertThat(captured.getBirthDate()).isNull();
    assertThat(captured.isLegalNamePresent()).isFalse();
    assertThat(captured.isRoadAddressPresent()).isFalse();
  }

  @Test
  void patchSellerProfileEnforcesRoleOriginCsrfAndRejectsRemovedAndUnknownFields()
      throws Exception {
    when(memberJwtService.verify("seller-jwt")).thenReturn(20L);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));
    when(signedCsrfService.verify("seller-jwt", "csrf-ok", "csrf-ok")).thenReturn(true);
    when(signedCsrfService.verify("seller-jwt", "csrf-a", "csrf-b")).thenReturn(false);

    // Non-SELLER role -> 403 FORBIDDEN
    when(memberJwtService.verify("member-jwt")).thenReturn(7L);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));
    mockMvc
        .perform(
            patch("/api/v1/seller/profile")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "member-jwt"), new Cookie("wm_csrf", "csrf-ok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"display_name\":\"타인수정\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    // Disallowed Origin -> 403 FORBIDDEN
    mockMvc
        .perform(
            patch("/api/v1/seller/profile")
                .header(HttpHeaders.ORIGIN, "https://evil.example")
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "seller-jwt"), new Cookie("wm_csrf", "csrf-ok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"display_name\":\"새 스토어\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    // Invalid CSRF -> 403 FORBIDDEN
    mockMvc
        .perform(
            patch("/api/v1/seller/profile")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header("X-CSRF-Token", "csrf-b")
                .cookie(new Cookie("wm_auth", "seller-jwt"), new Cookie("wm_csrf", "csrf-a"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"display_name\":\"새 스토어\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    // Removed DB ver6 fields (seller_type, review_status) -> 400 UNKNOWN_FIELD
    mockMvc
        .perform(
            patch("/api/v1/seller/profile")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "seller-jwt"), new Cookie("wm_csrf", "csrf-ok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"seller_type\":\"BUSINESS\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"));

    mockMvc
        .perform(
            patch("/api/v1/seller/profile")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header("X-CSRF-Token", "csrf-ok")
                .cookie(new Cookie("wm_auth", "seller-jwt"), new Cookie("wm_csrf", "csrf-ok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"review_status\":\"APPROVED\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"));
  }

  private SellerSelfProfileView sampleProfileView() {
    return new SellerSelfProfileView(
        "20",
        "꼬물 장난감 상점",
        "아이의 즐거운 놀이를 위한 장난감 상점입니다.",
        "0212345678",
        "https://example.com/store/20",
        "이예시",
        "1990-**-**",
        "06236",
        "서울특별시 강남구 테헤란로 100",
        "2층",
        "2026-12-14T01:00:00.000000Z",
        "2026-12-22T05:30:00.000000Z");
  }
}
