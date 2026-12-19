package com.ssafy.market.common.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;

public final class RequestContext {

  public static final String REQUEST_ID_HEADER = "X-Request-Id";
  public static final String REQUEST_ID_ATTRIBUTE = RequestContext.class.getName() + ".REQUEST_ID";
  public static final String MDC_REQUEST_ID_KEY = "requestId";

  private static final ThreadLocal<String> CURRENT_REQUEST_ID = new ThreadLocal<>();

  private RequestContext() {}

  public static void setRequestId(String requestId) {
    CURRENT_REQUEST_ID.set(requestId);
  }

  public static String currentRequestId() {
    String requestId = CURRENT_REQUEST_ID.get();
    return requestId != null ? requestId : UUID.randomUUID().toString();
  }

  public static String resolveRequestId(HttpServletRequest request) {
    if (request != null) {
      Object attribute = request.getAttribute(REQUEST_ID_ATTRIBUTE);
      if (attribute instanceof String requestId && !requestId.isBlank()) {
        return requestId;
      }
    }
    return currentRequestId();
  }

  public static void clear() {
    CURRENT_REQUEST_ID.remove();
  }
}
