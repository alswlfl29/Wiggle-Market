package com.ssafy.market.sale.controller;

import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.sale.dto.response.SaleSummaryResponse;
import com.ssafy.market.sale.service.PublicSaleQueryService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/sales")
@Profile("!bootstrap")
@PublicApi
@RequiredArgsConstructor
public class PublicSaleController {

  private final PublicSaleQueryService publicSaleQueryService;

  @GetMapping
  public PageResponse<SaleSummaryResponse> getSales(
      @RequestParam(name = "q", required = false) String q,
      @RequestParam(name = "category_id", required = false) String categoryId,
      @RequestParam(name = "display_status", required = false) String displayStatus,
      @RequestParam(name = "min_price", required = false) Long minPrice,
      @RequestParam(name = "max_price", required = false) Long maxPrice,
      @RequestParam(name = "sort", required = false) String sort,
      @RequestParam(name = "page", required = false) Integer page,
      @RequestParam(name = "size", required = false) Integer size,
      HttpServletRequest request) {
    if (request.getParameterMap().containsKey("region_id")
        || request.getParameterMap().containsKey("region")) {
      String forbiddenField =
          request.getParameterMap().containsKey("region_id") ? "region_id" : "region";
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          CommonErrorCode.INVALID_INPUT.defaultMessage(),
          List.of(
              new FieldErrorItem(
                  forbiddenField, "FORBIDDEN_FILTER", "티켓팅 판매 목록에서는 지역 필터를 사용할 수 없습니다.")));
    }
    return publicSaleQueryService.searchSales(
        q, categoryId, displayStatus, minPrice, maxPrice, sort, page, size);
  }
}
