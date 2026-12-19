package com.ssafy.market.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestTrackingFilter extends OncePerRequestFilter {

  private static final Pattern SAFE_REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String requestId =
        resolveOrGenerateRequestId(request.getHeader(RequestContext.REQUEST_ID_HEADER));
    request.setAttribute(RequestContext.REQUEST_ID_ATTRIBUTE, requestId);
    RequestContext.setRequestId(requestId);
    MDC.put(RequestContext.MDC_REQUEST_ID_KEY, requestId);
    response.setHeader(RequestContext.REQUEST_ID_HEADER, requestId);
    try {
      filterChain.doFilter(request, response);
    } finally {
      MDC.remove(RequestContext.MDC_REQUEST_ID_KEY);
      RequestContext.clear();
    }
  }

  private String resolveOrGenerateRequestId(String headerValue) {
    if (headerValue != null) {
      String trimmed = headerValue.trim();
      if (SAFE_REQUEST_ID_PATTERN.matcher(trimmed).matches()) {
        return trimmed;
      }
    }
    return UUID.randomUUID().toString();
  }
}
