package com.ssafy.market.common.error;

import com.ssafy.market.common.response.ApiMeta;

public record ApiErrorResponse(ApiError error, ApiMeta meta) {

  public static ApiErrorResponse of(ApiError error, ApiMeta meta) {
    return new ApiErrorResponse(error, meta);
  }
}
