package com.ssafy.market.auth.security;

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
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
@Profile("!bootstrap")
public class MemberAuthInterceptor implements HandlerInterceptor {
  public static final String MEMBER_ATTRIBUTE = AuthenticatedMember.class.getName();
  private static final String AUTH_COOKIE = "wm_auth";
  private static final String CSRF_COOKIE = "wm_csrf";

  private final MemberJwtService jwtService;
  private final MemberRoleMapper roleMapper;
  private final SignedCsrfService csrfService;
  private final Set<String> allowedOrigins;

  public MemberAuthInterceptor(
      MemberJwtService jwtService,
      MemberRoleMapper roleMapper,
      SignedCsrfService csrfService,
      @Value("${app.security.allowed-origins:http://127.0.0.1:5173}") String origins) {
    this.jwtService = jwtService;
    this.roleMapper = roleMapper;
    this.csrfService = csrfService;
    this.allowedOrigins =
        Arrays.stream(origins.split(","))
            .map(String::trim)
            .filter(value -> !value.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    if (allowedOrigins.isEmpty() || allowedOrigins.contains("*")) {
      throw new IllegalStateException("APP_ALLOWED_ORIGINS must list exact origins");
    }
  }

  @Override
  public boolean preHandle(
      HttpServletRequest request, HttpServletResponse response, Object handler) {
    if (!(handler instanceof HandlerMethod method)) {
      return true;
    }
    PublicApi publicApi = findPublicApi(method);
    if (publicApi != null) {
      if (publicApi.optionalAuth()) {
        resolveOptionalMember(request, response);
      }
      return true;
    }
    response.setHeader("Cache-Control", "no-store");
    String credential = cookieValue(request, AUTH_COOKIE);
    if (credential == null) {
      throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
    }
    long memberId;
    try {
      memberId = jwtService.verify(credential);
    } catch (InvalidMemberTokenException ex) {
      throw new ApiException(
          ex.expired() ? CommonErrorCode.TOKEN_EXPIRED : CommonErrorCode.UNAUTHENTICATED);
    }
    MemberRole role =
        roleMapper
            .findCurrentRole(memberId)
            .map(this::parseRole)
            .orElseThrow(() -> new ApiException(CommonErrorCode.UNAUTHENTICATED));
    RequireRole restriction =
        AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), RequireRole.class);
    if (restriction == null) {
      restriction =
          AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), RequireRole.class);
    }
    if (restriction != null && restriction.value() != role) {
      throw new ApiException(CommonErrorCode.FORBIDDEN);
    }
    if (isUnsafe(request.getMethod())) {
      String origin = request.getHeader("Origin");
      if (origin == null
          || !allowedOrigins.contains(origin)
          || !csrfService.verify(
              credential, cookieValue(request, CSRF_COOKIE), request.getHeader("X-CSRF-Token"))) {
        throw new ApiException(CommonErrorCode.FORBIDDEN);
      }
    }
    request.setAttribute(MEMBER_ATTRIBUTE, new AuthenticatedMember(memberId, role));
    return true;
  }

  private PublicApi findPublicApi(HandlerMethod method) {
    PublicApi annotation =
        AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), PublicApi.class);
    if (annotation != null) {
      return annotation;
    }
    return AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), PublicApi.class);
  }

  private void resolveOptionalMember(HttpServletRequest request, HttpServletResponse response) {
    String credential;
    try {
      credential = cookieValue(request, AUTH_COOKIE);
    } catch (ApiException ex) {
      return;
    }
    if (credential == null || credential.isBlank()) {
      return;
    }
    long memberId;
    try {
      memberId = jwtService.verify(credential);
    } catch (InvalidMemberTokenException ex) {
      return;
    }
    roleMapper
        .findCurrentRole(memberId)
        .flatMap(this::tryParseRole)
        .ifPresent(role -> {
          response.setHeader("Cache-Control", "no-store");
          request.setAttribute(MEMBER_ATTRIBUTE, new AuthenticatedMember(memberId, role));
        });
  }

  private java.util.Optional<MemberRole> tryParseRole(String role) {
    try {
      return java.util.Optional.of(MemberRole.valueOf(role));
    } catch (IllegalArgumentException ex) {
      return java.util.Optional.empty();
    }
  }

  private MemberRole parseRole(String role) {
    try {
      return MemberRole.valueOf(role);
    } catch (IllegalArgumentException ex) {
      throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
    }
  }

  private boolean isUnsafe(String method) {
    return "POST".equals(method)
        || "PUT".equals(method)
        || "PATCH".equals(method)
        || "DELETE".equals(method);
  }

  private String cookieValue(HttpServletRequest request, String name) {
    Cookie[] cookies = request.getCookies();
    if (cookies == null) {
      return null;
    }
    String found = null;
    for (Cookie cookie : cookies) {
      if (name.equals(cookie.getName())) {
        if (found != null) {
          throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
        }
        found = cookie.getValue();
      }
    }
    return found;
  }
}
