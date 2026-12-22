package com.ssafy.market.report.error;

import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum ReportErrorCode implements ErrorCode {
  OWN_REPORT_TARGET(HttpStatus.FORBIDDEN, "본인을 신고 대상으로 접수할 수 없습니다.", ErrorAction.NONE),
  DUPLICATE_REPORT(HttpStatus.CONFLICT, "이미 동일한 대상에 대해 접수된 신고가 있습니다.", ErrorAction.NONE);

  private final HttpStatus httpStatus;
  private final String defaultMessage;
  private final ErrorAction defaultAction;

  ReportErrorCode(HttpStatus httpStatus, String defaultMessage, ErrorAction defaultAction) {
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
