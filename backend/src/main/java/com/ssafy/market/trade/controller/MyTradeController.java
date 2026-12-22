package com.ssafy.market.trade.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.response.PageResponse;
import com.ssafy.market.trade.dto.response.MyTradePostResponse;
import com.ssafy.market.trade.dto.response.MyTradeResponse;
import com.ssafy.market.trade.service.MyTradeService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/me")
@Profile("!bootstrap")
@RequireRole(MemberRole.MEMBER)
@RequiredArgsConstructor
public class MyTradeController {

  private final MyTradeService myTradeService;

  @GetMapping("/trade-posts")
  public PageResponse<MyTradePostResponse> getMyTradePosts(
      @RequestParam(name = "q", required = false) String q,
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "page", required = false) Integer page,
      @RequestParam(name = "size", required = false) Integer size,
      HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return myTradeService.getMyTradePosts(member.id(), q, status, page, size);
  }

  @GetMapping("/trades")
  public PageResponse<MyTradeResponse> getMyTrades(
      @RequestParam(name = "perspective", required = false) String perspective,
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "page", required = false) Integer page,
      @RequestParam(name = "size", required = false) Integer size,
      HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return myTradeService.getMyTradeHistories(member.id(), perspective, status, page, size);
  }

  private AuthenticatedMember requireAuthenticatedMember(HttpServletRequest request) {
    Object attribute = request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    if (attribute instanceof AuthenticatedMember member) {
      return member;
    }
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
