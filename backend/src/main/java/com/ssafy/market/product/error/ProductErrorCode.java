package com.ssafy.market.product.error;

import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum ProductErrorCode implements ErrorCode {
  SALE_NOT_EDITABLE(HttpStatus.CONFLICT, "판매 시작 전이며 주문이 없는 본인 상품만 수정할 수 있습니다.", ErrorAction.RELOAD),
  PRODUCT_CHECK_REJECTED(
      HttpStatus.UNPROCESSABLE_CONTENT,
      "공식 인증 또는 리콜 검사 조건을 충족하지 못해 상품을 등록할 수 없습니다.",
      ErrorAction.EDIT_INPUT);

  private final HttpStatus httpStatus;
  private final String defaultMessage;
  private final ErrorAction defaultAction;

  ProductErrorCode(HttpStatus httpStatus, String defaultMessage, ErrorAction defaultAction) {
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
