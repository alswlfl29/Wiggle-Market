package com.ssafy.market.sale.dto.response;

import com.ssafy.market.order.dto.response.OrderStatusCountsResponse;
import java.util.List;

public record SellerSaleOrderListResponse(
    List<SellerOrderSummaryResponse> items,
    int page,
    int size,
    boolean hasNext,
    SaleSummaryResponse sale,
    OrderStatusCountsResponse counts) {

  public SellerSaleOrderListResponse {
    items = items == null ? List.of() : List.copyOf(items);
  }
}
