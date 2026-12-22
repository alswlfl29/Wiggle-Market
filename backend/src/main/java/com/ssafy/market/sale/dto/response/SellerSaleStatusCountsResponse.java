package com.ssafy.market.sale.dto.response;

public record SellerSaleStatusCountsResponse(
    long all, long scheduled, long onSale, long soldOut, long ended, long restricted) {

  public static SellerSaleStatusCountsResponse empty() {
    return new SellerSaleStatusCountsResponse(0L, 0L, 0L, 0L, 0L, 0L);
  }
}
