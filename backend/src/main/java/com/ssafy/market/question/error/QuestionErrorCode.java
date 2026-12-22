package com.ssafy.market.question.error;

import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum QuestionErrorCode implements ErrorCode {
  QUESTION_ALREADY_ANSWERED;

  public HttpStatus httpStatus() {
    return HttpStatus.CONFLICT;
  }

  public String code() {
    return name();
  }

  public String defaultMessage() {
    return "답변이 있는 질문은 수정할 수 없습니다.";
  }

  public ErrorAction defaultAction() {
    return ErrorAction.RELOAD;
  }
}
