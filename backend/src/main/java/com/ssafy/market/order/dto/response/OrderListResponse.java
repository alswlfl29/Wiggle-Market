package com.ssafy.market.order.dto.response;

import java.util.List;

public record OrderListResponse(
    List<OrderSummaryResponse> items,
    int page,
    int size,
    boolean hasNext,
    OrderStatusCountsResponse counts) {

  public OrderListResponse {
    items = items == null ? List.of() : List.copyOf(items);
  }
}
