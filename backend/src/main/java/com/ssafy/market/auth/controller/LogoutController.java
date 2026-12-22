package com.ssafy.market.auth.controller;

import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@Profile("!bootstrap")
@PublicApi
public class LogoutController {
  private final SignedCsrfService csrfService;
  private final Set<String> allowedOrigins;
  private final boolean cookieSecure;

  public LogoutController(
      SignedCsrfService csrfService,
      @Value("${app.security.allowed-origins:http://127.0.0.1:5173}") String origins,
      @Value("${app.security.cookie-secure:false}") boolean cookieSecure) {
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

  @PostMapping("/logout")
  public ResponseEntity<Void> logout(HttpServletRequest request) {
    String origin = request.getHeader(HttpHeaders.ORIGIN);
    if (origin == null || !allowedOrigins.contains(origin)) {
      throw new ApiException(CommonErrorCode.FORBIDDEN);
    }
    String auth = singleCookie(request, "wm_auth");
    String signup = singleCookie(request, "wm_signup");
    if (auth != null || signup != null) {
      String csrf = singleCookie(request, "wm_csrf");
      String header = request.getHeader("X-CSRF-Token");
      if ((auth != null && !csrfService.verify(auth, csrf, header))
          || (signup != null && !csrfService.verify(signup, csrf, header))) {
        throw new ApiException(CommonErrorCode.FORBIDDEN);
      }
    }
    return ResponseEntity.noContent()
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header(
            HttpHeaders.SET_COOKIE,
            expiredCookie("wm_auth", true),
            expiredCookie("wm_signup", true),
            expiredCookie("wm_csrf", false))
        .build();
  }

  private String expiredCookie(String name, boolean httpOnly) {
    return ResponseCookie.from(name, "")
        .path("/")
        .maxAge(0)
        .sameSite("Lax")
        .httpOnly(httpOnly)
        .secure(cookieSecure)
        .build()
        .toString();
  }

  private String singleCookie(HttpServletRequest request, String name) {
    String found = null;
    boolean present = false;
    if (request.getCookies() != null) {
      for (Cookie cookie : request.getCookies()) {
        if (name.equals(cookie.getName())) {
          if (present) {
            throw new ApiException(CommonErrorCode.FORBIDDEN);
          }
          present = true;
          found = cookie.getValue();
        }
      }
    }
    return found;
  }
}
