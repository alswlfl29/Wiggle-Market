package com.ssafy.market.question.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

@Getter
@RequiredArgsConstructor
public class NewAnswer {
  @Setter private Long id;
  private final long questionId;
  private final long authorId;
  private final String body;
}
