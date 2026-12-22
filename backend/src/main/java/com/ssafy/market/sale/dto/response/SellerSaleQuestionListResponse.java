package com.ssafy.market.sale.dto.response;

import com.ssafy.market.question.dto.response.QuestionCounts;
import com.ssafy.market.question.dto.response.QuestionResponse;
import java.util.List;

public record SellerSaleQuestionListResponse(
    List<QuestionResponse> items,
    int page,
    int size,
    boolean hasNext,
    SaleSummaryResponse sale,
    QuestionCounts counts) {

  public SellerSaleQuestionListResponse {
    items = items == null ? List.of() : List.copyOf(items);
  }
}
