package com.ssafy.market.question.dto.response;

import java.util.List;

public record QuestionPageResponse(
    List<QuestionResponse> items, int page, int size, boolean hasNext, QuestionCounts counts) {
  public QuestionPageResponse {
    items = List.copyOf(items);
  }
}
