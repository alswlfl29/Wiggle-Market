package com.ssafy.market.question.error;

import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum QuestionErrorCode implements ErrorCode {
  QUESTION_ALREADY_ANSWERED,
  ANSWER_EXISTS,
  QUESTION_DELETED;

  public HttpStatus httpStatus() {
    return HttpStatus.CONFLICT;
  }

  public String code() {
    return name();
  }

  public String defaultMessage() {
    return switch (this) {
      case QUESTION_ALREADY_ANSWERED -> "답변이 있는 질문은 수정할 수 없습니다.";
      case ANSWER_EXISTS -> "이미 답변이 등록된 질문입니다.";
      case QUESTION_DELETED -> "삭제된 질문에는 답변할 수 없습니다.";
    };
  }

  public ErrorAction defaultAction() {
    return ErrorAction.RELOAD;
  }
}
