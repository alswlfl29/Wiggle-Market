package com.ssafy.market.trade.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.trade.dto.request.TradePostCreateRequest;
import com.ssafy.market.trade.dto.request.TradePostUpdateRequest;
import com.ssafy.market.trade.dto.response.TradeDetailResponse;
import com.ssafy.market.trade.service.TradePostService;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/trade-posts")
@Profile("!bootstrap")
@RequireRole(MemberRole.MEMBER)
@RequiredArgsConstructor
public class TradePostController {

  private final TradePostService tradePostService;

  @PostMapping
  public ResponseEntity<TradeDetailResponse> createTradePost(
      @RequestBody(required = false) TradePostCreateRequest body, HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    TradeDetailResponse created = tradePostService.create(member, body);
    return ResponseEntity.created(URI.create("/api/v1/trade-posts/" + created.id())).body(created);
  }

  @PatchMapping("/{postId}")
  public TradeDetailResponse updateTradePost(
      @PathVariable("postId") String postId,
      @RequestBody(required = false) TradePostUpdateRequest body,
      HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return tradePostService.update(member, postId, body);
  }

  @DeleteMapping("/{postId}")
  public ResponseEntity<Void> deleteTradePost(
      @PathVariable("postId") String postId, HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    tradePostService.delete(member, postId);
    return ResponseEntity.noContent().build();
  }

  private AuthenticatedMember requireAuthenticatedMember(HttpServletRequest request) {
    Object attribute = request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    if (attribute instanceof AuthenticatedMember member) {
      return member;
    }
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
