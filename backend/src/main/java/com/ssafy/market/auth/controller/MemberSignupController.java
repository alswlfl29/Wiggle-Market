package com.ssafy.market.auth.controller;

import com.ssafy.market.auth.dto.request.MemberSignupRequest;
import com.ssafy.market.auth.dto.request.SellerSignupRequest;
import com.ssafy.market.auth.dto.response.MemberSignupResponse;
import com.ssafy.market.auth.dto.response.SellerSignupResponse;
import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.auth.service.MemberSignupService;
import com.ssafy.market.auth.service.SellerSignupService;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth/signups")
@Profile("!bootstrap")
@PublicApi
public class MemberSignupController {

  private static final String AUTH_COOKIE = "wm_auth";
  private static final String SIGNUP_COOKIE = "wm_signup";
  private static final String CSRF_COOKIE = "wm_csrf";
  private static final String CSRF_HEADER = "X-CSRF-Token";
  private static final String ME_LOCATION = "/api/v1/me";
  private static final String SELLER_PROFILE_LOCATION = "/api/v1/seller/profile";

  private final MemberSignupService memberSignupService;
  private final SellerSignupService sellerSignupService;
  private final SignedCsrfService csrfService;
  private final Set<String> allowedOrigins;
  private final boolean cookieSecure;

  public MemberSignupController(
      MemberSignupService memberSignupService,
      SellerSignupService sellerSignupService,
      SignedCsrfService csrfService,
      @Value("${app.security.allowed-origins:http://127.0.0.1:5173}") String origins,
      @Value("${app.security.cookie-secure:false}") boolean cookieSecure) {
    this.memberSignupService = memberSignupService;
    this.sellerSignupService = sellerSignupService;
    this.csrfService = csrfService;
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

  @PostMapping("/member")
  public ResponseEntity<MemberSignupResponse> signupMember(
      @RequestBody MemberSignupRequest request,
      HttpServletRequest httpRequest,
      HttpServletResponse httpResponse) {
    String signupTicket = verifySignupRequestSecurity(httpRequest, httpResponse);

    MemberSignupService.MemberSignupOutcome outcome =
        memberSignupService.signupMember(signupTicket, request);

    writeAuthCookies(httpResponse, outcome.authJwt(), outcome.csrfToken(), outcome.maxAgeSeconds());

    return ResponseEntity.status(HttpStatus.CREATED)
        .header(HttpHeaders.LOCATION, ME_LOCATION)
        .body(outcome.body());
  }

  @PostMapping("/seller")
  public ResponseEntity<SellerSignupResponse> signupSeller(
      @RequestBody SellerSignupRequest request,
      HttpServletRequest httpRequest,
      HttpServletResponse httpResponse) {
    String signupTicket = verifySignupRequestSecurity(httpRequest, httpResponse);

    SellerSignupService.SellerSignupOutcome outcome =
        sellerSignupService.signupSeller(signupTicket, request);

    writeAuthCookies(httpResponse, outcome.authJwt(), outcome.csrfToken(), outcome.maxAgeSeconds());

    return ResponseEntity.status(HttpStatus.CREATED)
        .header(HttpHeaders.LOCATION, SELLER_PROFILE_LOCATION)
        .body(outcome.body());
  }

  private String verifySignupRequestSecurity(
      HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
    httpResponse.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    httpResponse.setHeader("Referrer-Policy", "no-referrer");

    String origin = httpRequest.getHeader(HttpHeaders.ORIGIN);
    if (origin == null || !allowedOrigins.contains(origin)) {
      throw new ApiException(CommonErrorCode.FORBIDDEN);
    }

    String signupTicket = singleCookieValue(httpRequest, SIGNUP_COOKIE);
    if (signupTicket == null || signupTicket.isBlank()) {
      throw new ApiException(CommonErrorCode.SIGNUP_TICKET_EXPIRED);
    }

    String csrfCookie = singleCookieValue(httpRequest, CSRF_COOKIE);
    String csrfHeader = httpRequest.getHeader(CSRF_HEADER);
    if (!csrfService.verify(signupTicket, csrfCookie, csrfHeader)) {
      throw new ApiException(CommonErrorCode.FORBIDDEN);
    }
    return signupTicket;
  }

  private void writeAuthCookies(
      HttpServletResponse httpResponse, String authJwt, String csrfToken, long maxAgeSeconds) {
    httpResponse.addHeader(
        HttpHeaders.SET_COOKIE,
        buildCookie(AUTH_COOKIE, authJwt, "/", maxAgeSeconds, true).toString());
    httpResponse.addHeader(
        HttpHeaders.SET_COOKIE, buildCookie(SIGNUP_COOKIE, "", "/", 0, true).toString());
    httpResponse.addHeader(
        HttpHeaders.SET_COOKIE,
        buildCookie(CSRF_COOKIE, csrfToken, "/", maxAgeSeconds, false).toString());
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
