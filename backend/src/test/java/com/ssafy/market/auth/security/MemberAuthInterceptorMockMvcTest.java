package com.ssafy.market.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.web.RequestTrackingFilter;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

class MemberAuthInterceptorMockMvcTest {
  private static final String KEY =
      Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
  private static final Instant NOW = Instant.parse("2026-12-21T04:00:00Z");
  private static final String ORIGIN = "http://127.0.0.1:5173";

  private MemberRoleMapper roleMapper;
  private MemberJwtService jwtService;
  private SignedCsrfService csrfService;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    roleMapper = mock(MemberRoleMapper.class);
    jwtService = new MemberJwtService(KEY, clock);
    csrfService = new SignedCsrfService(jwtService);
    MemberAuthInterceptor interceptor =
        new MemberAuthInterceptor(jwtService, roleMapper, csrfService, ORIGIN);
    mockMvc =
        MockMvcBuilders.standaloneSetup(new TestController())
            .setControllerAdvice(new GlobalExceptionHandler(clock))
            .addInterceptors(interceptor)
            .addFilters(new RequestTrackingFilter())
            .build();
  }

  @Test
  void publicEndpointAllowsAnonymousButPrivateEndpointRequiresAuthCookie() throws Exception {
    mockMvc.perform(get("/api/v1/security-test/public")).andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/security-test/member"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    mockMvc
        .perform(get("/api/v1/security-test/member").cookie(new Cookie("wm_signup", "ticket")))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            get("/api/v1/security-test/member").header(HttpHeaders.AUTHORIZATION, "Bearer bogus"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void currentDatabaseRoleControlsAccessAndAdminDoesNotInheritMember() throws Exception {
    String token = jwtService.issue(7);
    when(roleMapper.findCurrentRole(7)).thenReturn(Optional.of("MEMBER"));
    mockMvc
        .perform(get("/api/v1/security-test/member").cookie(new Cookie("wm_auth", token)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.role").value("MEMBER"))
        .andExpect(jsonPath("$.id").value(7))
        .andExpect(header().string("Cache-Control", "no-store"));
    mockMvc
        .perform(get("/api/v1/security-test/seller").cookie(new Cookie("wm_auth", token)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    when(roleMapper.findCurrentRole(7)).thenReturn(Optional.of("SELLER"));
    mockMvc
        .perform(get("/api/v1/security-test/seller").cookie(new Cookie("wm_auth", token)))
        .andExpect(status().isOk());

    when(roleMapper.findCurrentRole(7)).thenReturn(Optional.of("ADMIN"));
    mockMvc
        .perform(get("/api/v1/security-test/admin").cookie(new Cookie("wm_auth", token)))
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/v1/security-test/member").cookie(new Cookie("wm_auth", token)))
        .andExpect(status().isForbidden());
  }

  @Test
  void removedMemberAndInvalidTokensAreRejectedWithoutEchoingCredential() throws Exception {
    String token = jwtService.issue(7);
    when(roleMapper.findCurrentRole(7)).thenReturn(Optional.empty());
    mockMvc
        .perform(get("/api/v1/security-test/member").cookie(new Cookie("wm_auth", token)))
        .andExpect(status().isUnauthorized());
    String response =
        mockMvc
            .perform(
                get("/api/v1/security-test/member")
                    .cookie(new Cookie("wm_auth", token.substring(0, token.length() - 2) + "xx")))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(response).doesNotContain(token);
    mockMvc
        .perform(
            get("/api/v1/security-test/member")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_auth", token)))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void expiredTokenGetsDistinctCode() throws Exception {
    String token =
        new MemberJwtService(KEY, Clock.fixed(NOW.minusSeconds(13 * 3600), ZoneOffset.UTC))
            .issue(7);
    mockMvc
        .perform(get("/api/v1/security-test/member").cookie(new Cookie("wm_auth", token)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("TOKEN_EXPIRED"));
  }

  @Test
  void correctlySignedSignupPurposeCannotActAsMemberAccessToken() throws Exception {
    JWTClaimsSet claims =
        new JWTClaimsSet.Builder()
            .issuer("wiggle-market")
            .audience("wiggle-market-api")
            .subject("7")
            .issueTime(Date.from(NOW))
            .expirationTime(Date.from(NOW.plusSeconds(3600)))
            .claim("kind", "signup_ticket")
            .build();
    SignedJWT ticket = new SignedJWT(SignedJWT.parse(jwtService.issue(7)).getHeader(), claims);
    ticket.sign(new MACSigner(Base64.getDecoder().decode(KEY)));
    mockMvc
        .perform(
            get("/api/v1/security-test/member").cookie(new Cookie("wm_auth", ticket.serialize())))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
  }

  @Test
  void unsafeRequestRequiresAllowedOriginAndCredentialBoundCsrf() throws Exception {
    String token = jwtService.issue(7);
    String csrf = csrfService.issue(token);
    when(roleMapper.findCurrentRole(7)).thenReturn(Optional.of("MEMBER"));
    mockMvc
        .perform(post("/api/v1/security-test/member").cookie(new Cookie("wm_auth", token)))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post("/api/v1/security-test/member")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .header("Origin", "https://attacker.example")
                .header("X-CSRF-Token", csrf))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post("/api/v1/security-test/member")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            post("/api/v1/security-test/member")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_csrf", csrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "wrong"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  }

  @Test
  void csrfValueCannotBeReusedForAnotherCredential() throws Exception {
    String oldToken = jwtService.issue(7);
    String csrf = csrfService.issue(oldToken);
    String newToken = jwtService.issue(8);
    when(roleMapper.findCurrentRole(8)).thenReturn(Optional.of("MEMBER"));
    mockMvc
        .perform(
            post("/api/v1/security-test/member")
                .cookie(new Cookie("wm_auth", newToken), new Cookie("wm_csrf", csrf))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", csrf))
        .andExpect(status().isForbidden());
  }

  @Test
  void optionalAuthPublicEndpointResolvesValidMemberAndFallsBackToAnonymous() throws Exception {
    mockMvc
        .perform(get("/api/v1/security-test/optional-public"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(false));

    String token = jwtService.issue(7);
    when(roleMapper.findCurrentRole(7)).thenReturn(Optional.of("MEMBER"));
    mockMvc
        .perform(get("/api/v1/security-test/optional-public").cookie(new Cookie("wm_auth", token)))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.authenticated").value(true))
        .andExpect(jsonPath("$.id").value(7))
        .andExpect(jsonPath("$.role").value("MEMBER"));

    String expiredToken =
        new MemberJwtService(KEY, Clock.fixed(NOW.minusSeconds(13 * 3600), ZoneOffset.UTC))
            .issue(7);
    mockMvc
        .perform(
            get("/api/v1/security-test/optional-public")
                .cookie(new Cookie("wm_auth", expiredToken)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(false));

    mockMvc
        .perform(
            get("/api/v1/security-test/optional-public")
                .cookie(new Cookie("wm_auth", token), new Cookie("wm_auth", token)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.authenticated").value(false));
  }

  @Test
  void keyMustBeStrongAndEachIssuedTokenIsUnique() {
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalStateException.class,
        () ->
            new MemberJwtService(
                Base64.getEncoder().encodeToString(new byte[16]), Clock.systemUTC()));
    assertThat(jwtService.issue(7)).isNotEqualTo(jwtService.issue(7));
  }

  @RestController
  @RequestMapping("/api/v1/security-test")
  static class TestController {
    @GetMapping("/public")
    @PublicApi
    Map<String, String> publicInfo() {
      return Map.of("message", "public");
    }

    @GetMapping("/optional-public")
    @PublicApi(optionalAuth = true)
    Map<String, Object> optionalPublicInfo(HttpServletRequest request) {
      AuthenticatedMember member =
          (AuthenticatedMember) request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
      if (member == null) {
        return Map.of("authenticated", false);
      }
      return Map.of("authenticated", true, "id", member.id(), "role", member.role().name());
    }

    @GetMapping("/member")
    @RequireRole(MemberRole.MEMBER)
    Map<String, Object> member(HttpServletRequest request) {
      AuthenticatedMember member =
          (AuthenticatedMember) request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
      return Map.of("id", member.id(), "role", member.role().name());
    }

    @PostMapping("/member")
    @RequireRole(MemberRole.MEMBER)
    Map<String, String> update() {
      return Map.of("result", "ok");
    }

    @GetMapping("/seller")
    @RequireRole(MemberRole.SELLER)
    Map<String, String> seller() {
      return Map.of("result", "ok");
    }

    @GetMapping("/admin")
    @RequireRole(MemberRole.ADMIN)
    Map<String, String> admin() {
      return Map.of("result", "ok");
    }
  }
}
