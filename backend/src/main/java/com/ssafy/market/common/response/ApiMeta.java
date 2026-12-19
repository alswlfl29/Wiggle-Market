package com.ssafy.market.common.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ssafy.market.common.web.RequestContext;
import com.ssafy.market.common.web.ServerTime;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;

public record ApiMeta(
    @JsonProperty("request_id") String requestId, @JsonProperty("server_time") String serverTime) {

  public static ApiMeta of(String requestId, Clock clock) {
    return new ApiMeta(requestId, ServerTime.now(clock));
  }

  public static ApiMeta from(HttpServletRequest request, Clock clock) {
    return new ApiMeta(RequestContext.resolveRequestId(request), ServerTime.now(clock));
  }

  public static ApiMeta current(Clock clock) {
    return new ApiMeta(RequestContext.currentRequestId(), ServerTime.now(clock));
  }
}
