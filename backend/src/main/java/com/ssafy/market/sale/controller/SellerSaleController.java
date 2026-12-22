package com.ssafy.market.sale.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.sale.dto.response.SellerOrderDetailResponse;
import com.ssafy.market.sale.dto.response.SellerSaleListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleOrderListResponse;
import com.ssafy.market.sale.dto.response.SellerSaleQuestionListResponse;
import com.ssafy.market.sale.service.SellerSaleQueryService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/seller/sales")
@Profile("!bootstrap")
@RequireRole(MemberRole.SELLER)
@RequiredArgsConstructor
public class SellerSaleController {

  private final SellerSaleQueryService sellerSaleQueryService;

  @GetMapping
  public SellerSaleListResponse listMySales(
      @RequestParam(name = "q", required = false) String q,
      @RequestParam(name = "display_status", required = false) String displayStatus,
      @RequestParam(name = "question_filter", required = false) String questionFilter,
      @RequestParam(name = "from", required = false) String from,
      @RequestParam(name = "to", required = false) String to,
      @RequestParam(name = "page", required = false) Integer page,
      @RequestParam(name = "size", required = false) Integer size,
      HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    return sellerSaleQueryService.searchMySales(
        member.id(), q, displayStatus, questionFilter, from, to, page, size);
  }

  @GetMapping("/{saleId}/orders")
  public SellerSaleOrderListResponse listSaleOrders(
      @PathVariable("saleId") String saleId,
      @RequestParam(name = "q", required = false) String q,
      @RequestParam(name = "from", required = false) String from,
      @RequestParam(name = "to", required = false) String to,
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "page", required = false) Integer page,
      @RequestParam(name = "size", required = false) Integer size,
      HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    return sellerSaleQueryService.getSaleOrders(
        member.id(), saleId, q, from, to, status, page, size);
  }

  @GetMapping("/{saleId}/orders/{orderId}")
  public SellerOrderDetailResponse getSaleOrderDetail(
      @PathVariable("saleId") String saleId,
      @PathVariable("orderId") String orderId,
      HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    return sellerSaleQueryService.getSaleOrderDetail(member.id(), saleId, orderId);
  }

  @GetMapping("/{saleId}/questions")
  public SellerSaleQuestionListResponse listSaleQuestions(
      @PathVariable("saleId") String saleId,
      @RequestParam(name = "q", required = false) String q,
      @RequestParam(name = "from", required = false) String from,
      @RequestParam(name = "to", required = false) String to,
      @RequestParam(name = "answer_status", required = false) String answerStatus,
      @RequestParam(name = "page", required = false) Integer page,
      @RequestParam(name = "size", required = false) Integer size,
      HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    return sellerSaleQueryService.getSaleQuestions(
        member.id(), saleId, q, from, to, answerStatus, page, size);
  }

  private AuthenticatedMember requireAuthenticatedMember(HttpServletRequest httpRequest) {
    if (httpRequest.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE)
        instanceof AuthenticatedMember member) {
      return member;
    }
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
