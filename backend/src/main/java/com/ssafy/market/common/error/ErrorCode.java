package com.ssafy.market.common.error;

import org.springframework.http.HttpStatus;

public interface ErrorCode {

  HttpStatus httpStatus();

  String code();

  String defaultMessage();

  ErrorAction defaultAction();
}
