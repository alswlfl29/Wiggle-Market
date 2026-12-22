package com.ssafy.market.auth.error;

import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum AuthErrorCode implements ErrorCode {
  OAUTH_EXCHANGE_EXPIRED(
      HttpStatus.UNAUTHORIZED, "인증 교환 코드가 만료되었습니다. 다시 로그인해 주세요.", ErrorAction.LOGIN),
  OAUTH_CODE_USED(HttpStatus.CONFLICT, "이미 사용된 인증 코드입니다. 다시 로그인해 주세요.", ErrorAction.LOGIN),
  DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "이미 사용 중인 닉네임입니다.", ErrorAction.EDIT_INPUT),
  DUPLICATE_ACCOUNT(HttpStatus.CONFLICT, "이미 사용 중인 계정 정보가 있습니다.", ErrorAction.EDIT_INPUT);

  private final HttpStatus httpStatus;
  private final String defaultMessage;
  private final ErrorAction defaultAction;

  AuthErrorCode(HttpStatus httpStatus, String defaultMessage, ErrorAction defaultAction) {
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
