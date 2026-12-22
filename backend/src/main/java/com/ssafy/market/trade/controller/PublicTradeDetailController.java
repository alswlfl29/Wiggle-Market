package com.ssafy.market.trade.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.PublicApi;
import com.ssafy.market.trade.dto.response.TradeDetailResponse;
import com.ssafy.market.trade.service.TradeDetailService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/trade-posts")
@Profile("!bootstrap")
@RequiredArgsConstructor
public class PublicTradeDetailController {

  private final TradeDetailService tradeDetailService;

  @GetMapping("/{postId}")
  @PublicApi(optionalAuth = true)
  public TradeDetailResponse getTradeDetail(
      @PathVariable("postId") String postId, HttpServletRequest request) {
    AuthenticatedMember member =
        (AuthenticatedMember) request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    return tradeDetailService.getTradeDetail(postId, member);
  }
}
