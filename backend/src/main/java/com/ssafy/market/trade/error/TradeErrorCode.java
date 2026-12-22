package com.ssafy.market.trade.error;

import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum TradeErrorCode implements ErrorCode {
  TRADE_NOT_EDITABLE(HttpStatus.CONFLICT, "현재 상태에서는 거래 글을 수정하거나 삭제할 수 없습니다.", ErrorAction.RELOAD),
  RESERVATION_PRECONDITION_FAILED(
      HttpStatus.CONFLICT, "최신 예약 이력이 변경되었습니다. 최신 상태를 확인한 뒤 다시 시도해 주세요.", ErrorAction.RELOAD),
  ALREADY_RESERVED(HttpStatus.CONFLICT, "이미 다른 대화 상대와 거래가 예약되어 있습니다.", ErrorAction.RELOAD),
  RESERVATION_ALREADY_COMPLETED(
      HttpStatus.CONFLICT, "이미 완료된 거래 예약은 취소할 수 없습니다.", ErrorAction.RELOAD),
  RESERVATION_CANCELLED(HttpStatus.CONFLICT, "이미 취소된 거래 예약은 완료할 수 없습니다.", ErrorAction.RELOAD);

  private final HttpStatus httpStatus;
  private final String defaultMessage;
  private final ErrorAction defaultAction;

  TradeErrorCode(HttpStatus httpStatus, String defaultMessage, ErrorAction defaultAction) {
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
