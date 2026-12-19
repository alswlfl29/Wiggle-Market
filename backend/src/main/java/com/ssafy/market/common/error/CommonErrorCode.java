package com.ssafy.market.common.error;

import org.springframework.http.HttpStatus;

public enum CommonErrorCode implements ErrorCode {
  INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값을 확인해 주세요.", ErrorAction.EDIT_INPUT),
  UNKNOWN_FIELD(HttpStatus.BAD_REQUEST, "허용되지 않은 필드가 포함되어 있습니다.", ErrorAction.EDIT_INPUT),
  INVALID_CURSOR(HttpStatus.BAD_REQUEST, "조회 위치 정보가 올바르지 않습니다.", ErrorAction.RELOAD),
  OAUTH_STATE_INVALID(HttpStatus.BAD_REQUEST, "인증 상태가 유효하지 않습니다. 다시 로그인해 주세요.", ErrorAction.LOGIN),

  UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다.", ErrorAction.LOGIN),
  TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "로그인이 만료되었습니다. 다시 로그인해 주세요.", ErrorAction.LOGIN),
  SIGNUP_TICKET_EXPIRED(HttpStatus.UNAUTHORIZED, "가입 인증이 만료되었습니다. 다시 진행해 주세요.", ErrorAction.LOGIN),

  FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다.", ErrorAction.NONE),
  OWN_POST(HttpStatus.FORBIDDEN, "본인이 작성한 글에는 요청할 수 없습니다.", ErrorAction.NONE),
  FILE_ACCESS_DENIED(HttpStatus.FORBIDDEN, "파일에 접근할 수 없습니다.", ErrorAction.NONE),

  RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 대상을 찾을 수 없습니다.", ErrorAction.RELOAD),
  ORDER_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "주문 요청을 찾을 수 없습니다.", ErrorAction.CHECK_ORDER),

  METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다.", ErrorAction.NONE),

  VERSION_CONFLICT(
      HttpStatus.CONFLICT, "다른 변경과 충돌했습니다. 최신 상태를 확인한 뒤 다시 시도해 주세요.", ErrorAction.RELOAD),
  IDEMPOTENCY_CONFLICT(
      HttpStatus.CONFLICT, "이미 처리 중인 요청과 충돌했습니다. 주문 상태를 확인해 주세요.", ErrorAction.CHECK_ORDER),
  STATE_CONFLICT(HttpStatus.CONFLICT, "현재 상태에서는 요청을 처리할 수 없습니다.", ErrorAction.RELOAD),

  FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "허용된 파일 크기를 초과했습니다.", ErrorAction.EDIT_INPUT),
  UNSUPPORTED_MEDIA_TYPE(
      HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 요청 형식입니다.", ErrorAction.EDIT_INPUT),

  RATE_LIMITED(
      HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.", ErrorAction.RETRY_LATER),

  INTERNAL_ERROR(
      HttpStatus.INTERNAL_SERVER_ERROR,
      "일시적인 오류가 발생했습니다. 현재 상태를 확인한 뒤 다시 시도해 주세요.",
      ErrorAction.RELOAD),
  EXTERNAL_LOOKUP_UNAVAILABLE(
      HttpStatus.BAD_GATEWAY,
      "외부 조회 서비스가 일시적으로 응답하지 않습니다. 잠시 후 다시 시도해 주세요.",
      ErrorAction.RETRY_LATER),
  SERVICE_UNAVAILABLE(
      HttpStatus.SERVICE_UNAVAILABLE,
      "서비스가 일시적으로 불안정합니다. 잠시 후 다시 시도해 주세요.",
      ErrorAction.RETRY_LATER);

  private final HttpStatus httpStatus;
  private final String defaultMessage;
  private final ErrorAction defaultAction;

  CommonErrorCode(HttpStatus httpStatus, String defaultMessage, ErrorAction defaultAction) {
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
