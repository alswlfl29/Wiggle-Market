package com.ssafy.market.meta.error;

import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum MetaErrorCode implements ErrorCode {
  REGION_MAPPING_FAILED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "등록되지 않은 지역 코드이거나 지역 단계가 일치하지 않습니다.",
      ErrorAction.EDIT_INPUT),
  CATEGORY_POLICY_INVALID(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "품목 등록 정책이 올바르지 않거나 등록할 수 없는 상태입니다.",
      ErrorAction.EDIT_INPUT);

  private final HttpStatus httpStatus;
  private final String defaultMessage;
  private final ErrorAction defaultAction;

  MetaErrorCode(HttpStatus httpStatus, String defaultMessage, ErrorAction defaultAction) {
    this.httpStatus = httpStatus;
    this.defaultMessage = defaultMessage;
    this.defaultAction = defaultAction;
  }

  @Override
  public HttpStatus httpStatus() {
    return httpStatus;
  }

  @Override
  public String code() {
    return name();
  }

  @Override
  public String defaultMessage() {
    return defaultMessage;
  }

  @Override
  public ErrorAction defaultAction() {
    return defaultAction;
  }
}
