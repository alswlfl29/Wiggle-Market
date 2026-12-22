package com.ssafy.market.sale.dto.response;

import java.util.List;

public record SellerSaleListResponse(
    List<SellerSaleIndexResponse> items,
    int page,
    int size,
    boolean hasNext,
    SellerSaleStatusCountsResponse counts) {

  public SellerSaleListResponse {
    items = items == null ? List.of() : List.copyOf(items);
  }
}
