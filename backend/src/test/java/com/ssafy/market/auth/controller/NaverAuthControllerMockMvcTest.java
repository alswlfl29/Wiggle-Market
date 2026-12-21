package com.ssafy.market.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.domain.AuthMemberRecord;
import com.ssafy.market.auth.domain.NaverUserProfile;
import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.oauth.NaverOAuthClient;
import com.ssafy.market.auth.oauth.NaverOAuthException;
import com.ssafy.market.auth.oauth.NaverOAuthProperties;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.auth.service.AuthReturnToValidator;
import com.ssafy.market.auth.service.NaverAuthService;
import com.ssafy.market.auth.service.OAuthExchangeCodeStore;
import com.ssafy.market.auth.service.OAuthStateStore;
import com.ssafy.market.auth.service.SignupTicketStore;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

class NaverAuthControllerMockMvcTest {

  private static final String JWT_KEY =
      Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
  private static final Instant START_TIME = Instant.parse("2026-12-21T06:00:00Z");
  private static final String ORIGIN = "http://127.0.0.1:5173";
  private static final String APP_CALLBACK = "http://127.0.0.1:5173/auth/callback";

  private MutableClock clock;
  private StubNaverOAuthClient oauthClient;
  private AuthMemberMapper authMemberMapper;
  private MemberRoleMapper memberRoleMapper;
  private MemberJwtService jwtService;
  private SignedCsrfService csrfService;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    clock = new MutableClock(START_TIME);
    oauthClient = new StubNaverOAuthClient();
    authMemberMapper = mock(AuthMemberMapper.class);
    memberRoleMapper = mock(MemberRoleMapper.class);
    PiiCipher piiCipher = mock(PiiCipher.class);
    jwtService = new MemberJwtService(JWT_KEY, clock);
    csrfService = new SignedCsrfService(jwtService);

    NaverOAuthProperties properties =
        new NaverOAuthProperties(
            "demo-client-id",
            "demo-client-secret",
            "http://127.0.0.1:8080/api/v1/auth/naver/callback",
            "https://nid.naver.com/oauth2.0/authorize",
            "https://nid.naver.com/oauth2.0/token",
            "https://openapi.naver.com/v1/nid/me",
            APP_CALLBACK);
    NaverAuthService service =
        new NaverAuthService(
            oauthClient,
            properties,
            new OAuthStateStore(clock),
            new OAuthExchangeCodeStore(clock),
            new SignupTicketStore(clock),
            new AuthReturnToValidator(),
            authMemberMapper,
            new PiiViewMapper(piiCipher),
            jwtService,
            csrfService,
            clock);
    NaverAuthController controller = new NaverAuthController(service, ORIGIN, false);
    MemberAuthInterceptor interceptor =
        new MemberAuthInterceptor(jwtService, memberRoleMapper, csrfService, ORIGIN);

    JsonMapper jsonMapper =
        JsonMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller, new ProtectedCheckController())
            .setControllerAdvice(
                new GlobalExceptionHandler(clock), new ApiResponseWrappingAdvice(clock, jsonMapper))
            .setMessageConverters(new JacksonJsonHttpMessageConverter(jsonMapper))
            .addInterceptors(interceptor)
            .addFilters(new RequestTrackingFilter())
            .addPlaceholderValue("unused", "unused")
            .build();
  }

  @Test
  void authorizeRedirectsToNaverWithStateCookieAndRejectsInvalidInputs() throws Exception {
    MvcResult ok =
        mockMvc
            .perform(get("/auth/naver/authorize").param("flow", "MEMBER").param("return_to", "/me"))
            .andExpect(status().isFound())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
            .andExpect(header().string("Referrer-Policy", "no-referrer"))
            .andReturn();
    String location = ok.getResponse().getHeader(HttpHeaders.LOCATION);
    assertThat(location).startsWith("https://nid.naver.com/oauth2.0/authorize?");
    assertThat(location).contains("state=");
    String setCookie = ok.getResponse().getHeader(HttpHeaders.SET_COOKIE);
    assertThat(setCookie)
        .contains("wm_oauth_state=")
        .contains("HttpOnly")
        .contains("SameSite=Lax")
        .contains("Path=/api/v1/auth/naver/callback")
        .contains("Max-Age=600");

    mockMvc
        .perform(get("/auth/naver/authorize").param("flow", "ADMIN"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("flow"));

    for (String badReturnTo :
        List.of("https://evil.example/me", "//evil.example/me", "javascript:alert(1)", "/\\evil")) {
      mockMvc
          .perform(
              get("/auth/naver/authorize").param("flow", "MEMBER").param("return_to", badReturnTo))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
          .andExpect(jsonPath("$.error.fields[0].field").value("return_to"));
    }

    oauthClient.configured = false;
    mockMvc
        .perform(get("/auth/naver/authorize").param("flow", "MEMBER"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.error.code").value("SERVICE_UNAVAILABLE"));
  }

  @Test
  void existingMemberFlowIssuesHttpOnlyAuthCookieAndPreservesCurrentRole() throws Exception {
    AuthStart start = startAuthorize("SELLER", "/seller/orders");
    oauthClient.nextProfile =
        new NaverUserProfile("naver-sub-1", "홍길동", "hong@example.com", "01012345678", null);
    when(authMemberMapper.findByNaverSubject("naver-sub-1"))
        .thenReturn(
            Optional.of(
                new AuthMemberRecord(
                    42L, "MEMBER", "홍길동", "hong@example.com", "01012345678", "꼬물이네", null, "역삼동")));

    MvcResult callback =
        mockMvc
            .perform(
                get("/auth/naver/callback")
                    .param("code", "naver-code-1")
                    .param("state", start.state())
                    .cookie(new Cookie("wm_oauth_state", start.stateCookie())))
            .andExpect(status().isSeeOther())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
            .andExpect(header().string("Referrer-Policy", "no-referrer"))
            .andReturn();
    String callbackLocation = callback.getResponse().getHeader(HttpHeaders.LOCATION);
    assertThat(callbackLocation).startsWith(APP_CALLBACK + "#exchange_code=");
    assertThat(callbackLocation).doesNotContain("hong@example.com").doesNotContain("01012345678");
    String exchangeCode = callbackLocation.substring((APP_CALLBACK + "#exchange_code=").length());

    mockMvc
        .perform(
            post("/auth/exchange")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"exchange_code\":\"" + exchangeCode + "\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    MvcResult exchanged =
        mockMvc
            .perform(
                post("/auth/exchange")
                    .header(HttpHeaders.ORIGIN, ORIGIN)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"exchange_code\":\"" + exchangeCode + "\"}"))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
            .andExpect(jsonPath("$.mode").value("AUTHENTICATED"))
            .andExpect(jsonPath("$.member.id").value("42"))
            .andExpect(jsonPath("$.member.role").value("MEMBER"))
            .andExpect(jsonPath("$.member.phone").value("010-****-5678"))
            .andExpect(jsonPath("$.member.region").value("역삼동"))
            .andExpect(jsonPath("$.return_to").value("/"))
            .andExpect(jsonPath("$.access_token").doesNotExist())
            .andExpect(jsonPath("$.token_type").doesNotExist())
            .andExpect(jsonPath("$.signup_ticket").doesNotExist())
            .andReturn();

    List<String> cookies = exchanged.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
    assertThat(cookies)
        .anyMatch(
            c -> c.startsWith("wm_auth=") && c.contains("HttpOnly") && c.contains("Max-Age=43200"));
    assertThat(cookies).anyMatch(c -> c.startsWith("wm_signup=") && c.contains("Max-Age=0"));
    assertThat(cookies).anyMatch(c -> c.startsWith("wm_csrf=") && !c.contains("HttpOnly"));

    String authJwt = extractCookieValue(cookies, "wm_auth");
    String csrf = extractCookieValue(cookies, "wm_csrf");
    assertThat(jwtService.verify(authJwt)).isEqualTo(42L);
    assertThat(csrfService.verify(authJwt, csrf, csrf)).isTrue();

    mockMvc
        .perform(
            post("/auth/exchange")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"exchange_code\":\"" + exchangeCode + "\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("OAUTH_CODE_USED"));
  }

  @Test
  void newMemberFlowIssuesSignupCookieAndCannotAccessMemberProtectedApi() throws Exception {
    AuthStart start = startAuthorize("MEMBER", "/trades/new");
    oauthClient.nextProfile =
        new NaverUserProfile(
            "naver-new-99", "김신규", null, "01099998888", "https://img.example/a.png");
    when(authMemberMapper.findByNaverSubject("naver-new-99")).thenReturn(Optional.empty());

    MvcResult callback =
        mockMvc
            .perform(
                get("/auth/naver/callback")
                    .param("code", "naver-code-new")
                    .param("state", start.state())
                    .cookie(new Cookie("wm_oauth_state", start.stateCookie())))
            .andExpect(status().isSeeOther())
            .andReturn();
    String exchangeCode =
        callback
            .getResponse()
            .getHeader(HttpHeaders.LOCATION)
            .substring((APP_CALLBACK + "#exchange_code=").length());

    MvcResult exchanged =
        mockMvc
            .perform(
                post("/auth/exchange")
                    .header(HttpHeaders.ORIGIN, ORIGIN)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"exchange_code\":\"" + exchangeCode + "\"}"))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
            .andExpect(jsonPath("$.mode").value("SIGNUP_REQUIRED"))
            .andExpect(jsonPath("$.flow").value("MEMBER"))
            .andExpect(jsonPath("$.basic.name").value("김신규"))
            .andExpect(jsonPath("$.basic.email").doesNotExist())
            .andExpect(jsonPath("$.basic.phone").value("01099998888"))
            .andExpect(jsonPath("$.missing_fields[0]").value("email"))
            .andExpect(jsonPath("$.return_to").value("/trades/new"))
            .andExpect(jsonPath("$.signup_ticket").doesNotExist())
            .andExpect(jsonPath("$.access_token").doesNotExist())
            .andReturn();

    List<String> cookies = exchanged.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
    assertThat(cookies)
        .anyMatch(
            c -> c.startsWith("wm_signup=") && c.contains("HttpOnly") && c.contains("Max-Age=600"));
    assertThat(cookies).anyMatch(c -> c.startsWith("wm_auth=") && c.contains("Max-Age=0"));
    String signupTicket = extractCookieValue(cookies, "wm_signup");
    String csrf = extractCookieValue(cookies, "wm_csrf");
    assertThat(csrfService.verify(signupTicket, csrf, csrf)).isTrue();

    mockMvc
        .perform(get("/protected/member").cookie(new Cookie("wm_signup", signupTicket)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    mockMvc
        .perform(get("/protected/member").cookie(new Cookie("wm_auth", signupTicket)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
  }

  @Test
  void callbackRejectsStateMismatchReuseExpirationAndProviderFailureWithFixedRedirect()
      throws Exception {
    AuthStart mismatchStart = startAuthorize("MEMBER", "/me");
    mockMvc
        .perform(
            get("/auth/naver/callback")
                .param("code", "code-1")
                .param("state", mismatchStart.state())
                .cookie(new Cookie("wm_oauth_state", "wrong-cookie")))
        .andExpect(status().isSeeOther())
        .andExpect(
            header().string(HttpHeaders.LOCATION, APP_CALLBACK + "#error=OAUTH_STATE_INVALID"));

    AuthStart reuseStart = startAuthorize("MEMBER", "/me");
    oauthClient.nextProfile =
        new NaverUserProfile("naver-sub-reuse", "사용자", "u@example.com", "01011112222", null);
    mockMvc
        .perform(
            get("/auth/naver/callback")
                .param("code", "code-2")
                .param("state", reuseStart.state())
                .cookie(new Cookie("wm_oauth_state", reuseStart.stateCookie())))
        .andExpect(status().isSeeOther())
        .andExpect(
            header()
                .string(
                    HttpHeaders.LOCATION,
                    org.hamcrest.Matchers.startsWith(APP_CALLBACK + "#exchange_code=")));
    mockMvc
        .perform(
            get("/auth/naver/callback")
                .param("code", "code-2")
                .param("state", reuseStart.state())
                .cookie(new Cookie("wm_oauth_state", reuseStart.stateCookie())))
        .andExpect(status().isSeeOther())
        .andExpect(
            header().string(HttpHeaders.LOCATION, APP_CALLBACK + "#error=OAUTH_STATE_INVALID"));

    AuthStart expiredStart = startAuthorize("MEMBER", "/me");
    clock.advance(Duration.ofMinutes(11));
    mockMvc
        .perform(
            get("/auth/naver/callback")
                .param("code", "code-3")
                .param("state", expiredStart.state())
                .cookie(new Cookie("wm_oauth_state", expiredStart.stateCookie())))
        .andExpect(status().isSeeOther())
        .andExpect(
            header().string(HttpHeaders.LOCATION, APP_CALLBACK + "#error=OAUTH_STATE_INVALID"));

    AuthStart cancelStart = startAuthorize("MEMBER", "/me");
    mockMvc
        .perform(
            get("/auth/naver/callback")
                .param("error", "access_denied")
                .param("state", cancelStart.state())
                .cookie(new Cookie("wm_oauth_state", cancelStart.stateCookie())))
        .andExpect(status().isSeeOther())
        .andExpect(header().string(HttpHeaders.LOCATION, APP_CALLBACK + "#error=OAUTH_CANCELLED"));

    AuthStart providerFailStart = startAuthorize("MEMBER", "/me");
    oauthClient.throwOnFetch = new NaverOAuthException("OAUTH_PROVIDER_ERROR");
    mockMvc
        .perform(
            get("/auth/naver/callback")
                .param("code", "code-4")
                .param("state", providerFailStart.state())
                .cookie(new Cookie("wm_oauth_state", providerFailStart.stateCookie())))
        .andExpect(status().isSeeOther())
        .andExpect(
            header().string(HttpHeaders.LOCATION, APP_CALLBACK + "#error=OAUTH_PROVIDER_ERROR"));
  }

  @Test
  void expiredExchangeCodeReturns401() throws Exception {
    AuthStart start = startAuthorize("MEMBER", "/me");
    oauthClient.nextProfile =
        new NaverUserProfile("naver-exp-1", "만료", "exp@example.com", "01022223333", null);
    MvcResult callback =
        mockMvc
            .perform(
                get("/auth/naver/callback")
                    .param("code", "code-exp")
                    .param("state", start.state())
                    .cookie(new Cookie("wm_oauth_state", start.stateCookie())))
            .andExpect(status().isSeeOther())
            .andReturn();
    String exchangeCode =
        callback
            .getResponse()
            .getHeader(HttpHeaders.LOCATION)
            .substring((APP_CALLBACK + "#exchange_code=").length());

    clock.advance(Duration.ofMinutes(6));
    mockMvc
        .perform(
            post("/auth/exchange")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"exchange_code\":\"" + exchangeCode + "\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("OAUTH_EXCHANGE_EXPIRED"));
  }

  private AuthStart startAuthorize(String flow, String returnTo) throws Exception {
    MvcResult res =
        mockMvc
            .perform(get("/auth/naver/authorize").param("flow", flow).param("return_to", returnTo))
            .andExpect(status().isFound())
            .andReturn();
    URI location = URI.create(res.getResponse().getHeader(HttpHeaders.LOCATION));
    String state =
        UriComponentsBuilder.fromUri(location).build().getQueryParams().getFirst("state");
    String stateCookie =
        extractCookieValue(res.getResponse().getHeaders(HttpHeaders.SET_COOKIE), "wm_oauth_state");
    return new AuthStart(state, stateCookie);
  }

  private static String extractCookieValue(List<String> setCookies, String name) {
    for (String header : setCookies) {
      if (header.startsWith(name + "=")) {
        int end = header.indexOf(';');
        return header.substring(name.length() + 1, end > 0 ? end : header.length());
      }
    }
    throw new AssertionError("Missing cookie: " + name);
  }

  private record AuthStart(String state, String stateCookie) {}

  static class StubNaverOAuthClient implements NaverOAuthClient {
    boolean configured = true;
    NaverUserProfile nextProfile;
    RuntimeException throwOnFetch;

    @Override
    public boolean isConfigured() {
      return configured;
    }

    @Override
    public URI buildAuthorizeUri(String state) {
      return URI.create(
          "https://nid.naver.com/oauth2.0/authorize?response_type=code&client_id=demo&state="
              + state);
    }

    @Override
    public NaverUserProfile fetchProfile(String authorizationCode, String state) {
      if (throwOnFetch != null) {
        RuntimeException ex = throwOnFetch;
        throwOnFetch = null;
        throw ex;
      }
      return nextProfile;
    }
  }

  static class MutableClock extends Clock {
    private Instant instant;

    MutableClock(Instant initial) {
      this.instant = initial;
    }

    void advance(Duration duration) {
      this.instant = this.instant.plus(duration);
    }

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return instant;
    }
  }

  @RestController
  @RequestMapping("/protected")
  static class ProtectedCheckController {
    @GetMapping("/member")
    @RequireRole(MemberRole.MEMBER)
    Map<String, String> memberOnly() {
      return Map.of("ok", "true");
    }
  }
}
