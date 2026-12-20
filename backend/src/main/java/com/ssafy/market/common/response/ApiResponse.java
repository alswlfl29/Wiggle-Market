package com.ssafy.market.common.response;

public record ApiResponse<T>(T data, ApiMeta meta) {

  public static <T> ApiResponse<T> of(T data, ApiMeta meta) {
    return new ApiResponse<>(data, meta);
  }
}
