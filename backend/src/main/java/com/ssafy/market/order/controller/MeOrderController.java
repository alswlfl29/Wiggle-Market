package com.ssafy.market.order.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.order.dto.response.OrderListResponse;
import com.ssafy.market.order.service.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/me/orders")
@Profile("!bootstrap")
@RequiredArgsConstructor
public class MeOrderController {

  private final OrderService orderService;

  @GetMapping
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<OrderListResponse> getMyOrders(
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "from", required = false) String from,
      @RequestParam(name = "to", required = false) String to,
      @RequestParam(name = "page", required = false) Integer page,
      @RequestParam(name = "size", required = false) Integer size,
      HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    OrderListResponse response =
        orderService.getMyOrders(member.id(), status, from, to, page, size);
    return ResponseEntity.ok(response);
  }

  private AuthenticatedMember requireAuthenticatedMember(HttpServletRequest httpRequest) {
    AuthenticatedMember member =
        (AuthenticatedMember) httpRequest.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    if (member == null) {
      throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
    }
    return member;
  }
}
