package com.ssafy.market.question.domain;

import lombok.Getter;
import lombok.Setter;

@Getter
public class NewQuestion {
  @Setter private Long id;
  private final long saleId;
  private final long authorId;
  private final String title;
  private final String body;

  public NewQuestion(long saleId, long authorId, String title, String body) {
    this.saleId = saleId;
    this.authorId = authorId;
    this.title = title;
    this.body = body;
  }
}
