package com.ssafy.market.home.dto.response;

import com.ssafy.market.sale.dto.response.SaleSummaryResponse;
import com.ssafy.market.trade.dto.response.TradeSummaryResponse;
import java.util.List;

public record HomeResponse(
    List<SaleSummaryResponse> todaySales,
    List<SaleSummaryResponse> upcomingSales,
    List<TradeSummaryResponse> nearbyTrades) {

  public HomeResponse {
    todaySales = todaySales == null ? List.of() : List.copyOf(todaySales);
    upcomingSales = upcomingSales == null ? List.of() : List.copyOf(upcomingSales);
    nearbyTrades = nearbyTrades == null ? List.of() : List.copyOf(nearbyTrades);
  }
}
