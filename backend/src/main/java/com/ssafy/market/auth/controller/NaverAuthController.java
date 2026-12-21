package com.ssafy.market.auth.controller;

import com.ssafy.market.auth.dto.request.AuthExchangeRequest;
import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.auth.service.NaverAuthService;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@Profile("!bootstrap")
@PublicApi
public class NaverAuthController {

  private static final String OAUTH_STATE_COOKIE = "wm_oauth_state";
  private static final String OAUTH_CALLBACK_PATH = "/api/v1/auth/naver/callback";
  private static final String AUTH_COOKIE = "wm_auth";
  private static final String SIGNUP_COOKIE = "wm_signup";
  private static final String CSRF_COOKIE = "wm_csrf";

  private final NaverAuthService naverAuthService;
  private final Set<String> allowedOrigins;
  private final boolean cookieSecure;

  public NaverAuthController(
      NaverAuthService naverAuthService,
      @Value("${app.security.allowed-origins:http://127.0.0.1:5173}") String origins,
      @Value("${app.security.cookie-secure:false}") boolean cookieSecure) {
    this.naverAuthService = naverAuthService;
    this.allowedOrigins =
        Arrays.stream(origins.split(","))
            .map(String::trim)
            .filter(value -> !value.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    if (allowedOrigins.isEmpty() || allowedOrigins.contains("*")) {
      throw new IllegalStateException("APP_ALLOWED_ORIGINS must list exact origins");
    }
    this.cookieSecure = cookieSecure;
  }

  @GetMapping("/naver/authorize")
  public ResponseEntity<Void> authorize(
      @RequestParam(name = "flow", required = false) String flow,
      @RequestParam(name = "return_to", required = false) String returnTo) {
    NaverAuthService.AuthorizeStartResult result = naverAuthService.startAuthorize(flow, returnTo);
    ResponseCookie stateCookie =
        buildCookie(
            OAUTH_STATE_COOKIE,
            result.stateCookieToken(),
            OAUTH_CALLBACK_PATH,
            result.maxAgeSeconds(),
            true);
    return ResponseEntity.status(HttpStatus.FOUND)
        .header(HttpHeaders.LOCATION, result.location().toASCIIString())
        .header(HttpHeaders.SET_COOKIE, stateCookie.toString())
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header("Referrer-Policy", "no-referrer")
        .build();
  }

  @GetMapping("/naver/callback")
  public ResponseEntity<Void> callback(
      @RequestParam(name = "code", required = false) String code,
      @RequestParam(name = "state", required = false) String state,
      @RequestParam(name = "error", required = false) String error,
      HttpServletRequest request) {
    String stateCookieToken = singleCookieValue(request, OAUTH_STATE_COOKIE);
    URI redirect = naverAuthService.handleCallback(code, state, error, stateCookieToken);
    ResponseCookie clearStateCookie =
        buildCookie(OAUTH_STATE_COOKIE, "", OAUTH_CALLBACK_PATH, 0, true);
    return ResponseEntity.status(HttpStatus.SEE_OTHER)
        .header(HttpHeaders.LOCATION, redirect.toASCIIString())
        .header(HttpHeaders.SET_COOKIE, clearStateCookie.toString())
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header("Referrer-Policy", "no-referrer")
        .build();
  }

  @PostMapping("/exchange")
  public Object exchange(
      @Valid @RequestBody AuthExchangeRequest request,
      HttpServletRequest httpRequest,
      HttpServletResponse httpResponse) {
    httpResponse.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    httpResponse.setHeader("Referrer-Policy", "no-referrer");
    String origin = httpRequest.getHeader(HttpHeaders.ORIGIN);
    if (origin == null || !allowedOrigins.contains(origin)) {
      throw new ApiException(CommonErrorCode.FORBIDDEN);
    }

    NaverAuthService.AuthExchangeOutcome outcome =
        naverAuthService.exchangeCode(request.exchangeCode());
    if (outcome instanceof NaverAuthService.AuthExchangeOutcome.Authenticated authenticated) {
      httpResponse.addHeader(
          HttpHeaders.SET_COOKIE,
          buildCookie(
                  AUTH_COOKIE, authenticated.authJwt(), "/", authenticated.maxAgeSeconds(), true)
              .toString());
      httpResponse.addHeader(
          HttpHeaders.SET_COOKIE, buildCookie(SIGNUP_COOKIE, "", "/", 0, true).toString());
      httpResponse.addHeader(
          HttpHeaders.SET_COOKIE,
          buildCookie(
                  CSRF_COOKIE, authenticated.csrfToken(), "/", authenticated.maxAgeSeconds(), false)
              .toString());
      return authenticated.body();
    }
    NaverAuthService.AuthExchangeOutcome.SignupRequired signupRequired =
        (NaverAuthService.AuthExchangeOutcome.SignupRequired) outcome;
    httpResponse.addHeader(
        HttpHeaders.SET_COOKIE, buildCookie(AUTH_COOKIE, "", "/", 0, true).toString());
    httpResponse.addHeader(
        HttpHeaders.SET_COOKIE,
        buildCookie(
                SIGNUP_COOKIE,
                signupRequired.signupTicket(),
                "/",
                signupRequired.maxAgeSeconds(),
                true)
            .toString());
    httpResponse.addHeader(
        HttpHeaders.SET_COOKIE,
        buildCookie(
                CSRF_COOKIE, signupRequired.csrfToken(), "/", signupRequired.maxAgeSeconds(), false)
            .toString());
    return signupRequired.body();
  }

  private ResponseCookie buildCookie(
      String name, String value, String path, long maxAgeSeconds, boolean httpOnly) {
    return ResponseCookie.from(name, value)
        .httpOnly(httpOnly)
        .secure(cookieSecure)
        .sameSite("Lax")
        .path(path)
        .maxAge(maxAgeSeconds)
        .build();
  }

  private String singleCookieValue(HttpServletRequest request, String name) {
    Cookie[] cookies = request.getCookies();
    if (cookies == null) {
      return null;
    }
    String found = null;
    for (Cookie cookie : cookies) {
      if (name.equals(cookie.getName())) {
        if (found != null) {
          return null;
        }
        found = cookie.getValue();
      }
    }
    return found;
  }
}
