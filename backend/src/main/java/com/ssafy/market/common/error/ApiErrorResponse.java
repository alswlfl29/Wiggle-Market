package com.ssafy.market.common.error;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ssafy.market.common.response.ApiMeta;

public record ApiErrorResponse(
    @JsonProperty("error") ApiError error, @JsonProperty("meta") ApiMeta meta) {

  public static ApiErrorResponse of(ApiError error, ApiMeta meta) {
    return new ApiErrorResponse(error, meta);
  }
}
