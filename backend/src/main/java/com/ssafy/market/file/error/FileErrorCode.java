package com.ssafy.market.file.error;

import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum FileErrorCode implements ErrorCode {
  FILE_NOT_FOUND(HttpStatus.NOT_FOUND, "파일을 찾을 수 없습니다.", ErrorAction.NONE),
  FILE_STORAGE_UNAVAILABLE(
      HttpStatus.SERVICE_UNAVAILABLE,
      "파일 저장소를 일시적으로 사용할 수 없습니다. 잠시 후 다시 시도해 주세요.",
      ErrorAction.RETRY_LATER);

  private final HttpStatus httpStatus;
  private final String defaultMessage;
  private final ErrorAction defaultAction;

  FileErrorCode(HttpStatus httpStatus, String defaultMessage, ErrorAction defaultAction) {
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
