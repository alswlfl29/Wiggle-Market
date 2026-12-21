package com.ssafy.market.sale.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.sale.dto.response.SaleCertificationResponse;
import com.ssafy.market.sale.dto.response.SaleDetailResponse;
import com.ssafy.market.sale.dto.response.SaleNoticeResponse;
import com.ssafy.market.sale.service.PublicSaleDetailService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/sales")
@Profile("!bootstrap")
@RequiredArgsConstructor
public class PublicSaleDetailController {

  private final PublicSaleDetailService publicSaleDetailService;

  @GetMapping("/{saleId}")
  @PublicApi(optionalAuth = true)
  public SaleDetailResponse getSaleDetail(
      @PathVariable("saleId") String saleId, HttpServletRequest request) {
    AuthenticatedMember member =
        (AuthenticatedMember) request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    return publicSaleDetailService.getSaleDetail(saleId, member);
  }

  @GetMapping("/{saleId}/notice")
  @PublicApi
  public SaleNoticeResponse getSaleNotice(@PathVariable("saleId") String saleId) {
    return publicSaleDetailService.getSaleNotice(saleId);
  }

  @GetMapping("/{saleId}/certification")
  @PublicApi
  public SaleCertificationResponse getSaleCertification(@PathVariable("saleId") String saleId) {
    return publicSaleDetailService.getSaleCertification(saleId);
  }
}
