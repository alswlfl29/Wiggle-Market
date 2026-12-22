package com.ssafy.market.order.error;

import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum OrderErrorCode implements ErrorCode {
  SALE_NOT_STARTED(HttpStatus.CONFLICT, "아직 판매 시작 전인 상품입니다.", ErrorAction.RELOAD),
  SALE_ENDED(HttpStatus.CONFLICT, "판매가 종료된 상품입니다.", ErrorAction.RELOAD),
  PRODUCT_RESTRICTED(HttpStatus.CONFLICT, "인증 또는 리콜 제한으로 구매할 수 없는 상품입니다.", ErrorAction.RELOAD),
  SOLD_OUT(HttpStatus.CONFLICT, "확보 가능한 재고가 부족합니다.", ErrorAction.RELOAD),
  MEMBER_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "회원별 누적 구매 한도를 초과했습니다.", ErrorAction.RELOAD),
  RESERVATION_EXPIRED(HttpStatus.CONFLICT, "재고 확보 기한이 만료되었습니다. 다시 시도해 주세요.", ErrorAction.RELOAD),
  RESERVATION_NOT_AVAILABLE(HttpStatus.CONFLICT, "이미 사용되었거나 해제된 재고 확보 건입니다.", ErrorAction.RELOAD),
  RESERVATION_MISMATCH(
      HttpStatus.CONFLICT, "요청한 판매 정보 또는 수량이 재고 확보 건과 일치하지 않습니다.", ErrorAction.RELOAD),
  ORDER_EXPIRED(HttpStatus.CONFLICT, "결제 가능 기한이 만료된 주문입니다.", ErrorAction.RELOAD),
  ORDER_NOT_CANCELLABLE(HttpStatus.CONFLICT, "취소할 수 없는 주문 상태입니다.", ErrorAction.RELOAD),
  PAYMENT_IN_PROGRESS(
      HttpStatus.CONFLICT, "결제 승인이 진행 중입니다. 잠시 후 결과를 확인해 주세요.", ErrorAction.CHECK_ORDER),
  PAYMENT_AMOUNT_MISMATCH(
      HttpStatus.UNPROCESSABLE_CONTENT, "서버 계산 결제 금액과 일치하지 않습니다.", ErrorAction.RELOAD),
  PAYMENT_KEY_MISMATCH(
      HttpStatus.UNPROCESSABLE_CONTENT, "결제 키가 주문 정보와 일치하지 않습니다.", ErrorAction.CHECK_ORDER);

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
