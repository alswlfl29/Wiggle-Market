package com.ssafy.market.order.error;

import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum OrderErrorCode implements ErrorCode {
  SALE_NOT_STARTED(HttpStatus.CONFLICT, "아직 판매 시작 전인 상품입니다.", ErrorAction.RELOAD),
  SALE_ENDED(HttpStatus.CONFLICT, "판매가 종료된 상품입니다.", ErrorAction.RELOAD),
  PRODUCT_RESTRICTED(HttpStatus.CONFLICT, "인증 또는 리콜 제한으로 구매할 수 없는 상품입니다.", ErrorAction.RELOAD),
  SOLD_OUT(HttpStatus.CONFLICT, "확보 가능한 재고가 부족합니다.", ErrorAction.RELOAD),
  MEMBER_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "회원별 누적 구매 한도를 초과했습니다.", ErrorAction.RELOAD);

  private final HttpStatus httpStatus;
  private final String defaultMessage;
  private final ErrorAction defaultAction;

  OrderErrorCode(HttpStatus httpStatus, String defaultMessage, ErrorAction defaultAction) {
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
