package com.ssafy.market.trade.controller;

import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.trade.dto.response.TradeSummaryResponse;
import com.ssafy.market.trade.service.PublicTradeQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/trade-posts")
@Profile("!bootstrap")
@PublicApi
@RequiredArgsConstructor
public class PublicTradeController {

  private final PublicTradeQueryService publicTradeQueryService;

  @GetMapping
  public PageResponse<TradeSummaryResponse> getTradePosts(
      @RequestParam(name = "q", required = false) String q,
      @RequestParam(name = "trade_type", required = false) String tradeType,
      @RequestParam(name = "category_id", required = false) String categoryId,
      @RequestParam(name = "region_id", required = false) String regionId,
      @RequestParam(name = "min_price", required = false) Long minPrice,
      @RequestParam(name = "max_price", required = false) Long maxPrice,
      @RequestParam(name = "exclude_completed", required = false) Boolean excludeCompleted,
      @RequestParam(name = "sort", required = false) String sort,
      @RequestParam(name = "page", required = false) Integer page,
      @RequestParam(name = "size", required = false) Integer size) {
    return publicTradeQueryService.searchTradePosts(
        q, tradeType, categoryId, regionId, minPrice, maxPrice, excludeCompleted, sort, page, size);
  }
}
