package com.ssafy.market.common.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ApiResponse<T>(@JsonProperty("data") T data, @JsonProperty("meta") ApiMeta meta) {

  public static <T> ApiResponse<T> of(T data, ApiMeta meta) {
    return new ApiResponse<>(data, meta);
  }
}
