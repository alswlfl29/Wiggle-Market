package com.ssafy.market.question.dto.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import lombok.Getter;

@Getter
public class QuestionPatchRequest {
  private String title;
  private String body;

  public QuestionPatchRequest() {}

  @JsonSetter(nulls = Nulls.FAIL)
  public void setTitle(String title) {
    this.title = title;
  }

  @JsonSetter(nulls = Nulls.FAIL)
  public void setBody(String body) {
    this.body = body;
  }
}
