package com.ssafy.market.order.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.order.dto.request.CreateOrderReservationRequest;
import com.ssafy.market.order.dto.response.OrderReservationResponse;
import com.ssafy.market.order.service.OrderReservationResult;
import com.ssafy.market.order.service.OrderReservationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/order-reservations")
@Profile("!bootstrap")
@RequiredArgsConstructor
public class OrderReservationController {

  private final OrderReservationService orderReservationService;

  @PostMapping
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<OrderReservationResponse> createReservation(
      @Valid @RequestBody CreateOrderReservationRequest request, HttpServletRequest httpRequest) {
    AuthenticatedMember member =
        (AuthenticatedMember) httpRequest.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    if (member == null) {
      throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
    }
    OrderReservationResult result = orderReservationService.createReservation(member.id(), request);
    OrderReservationResponse response = OrderReservationResponse.from(result.reservation());
    if (result.created()) {
      URI location = URI.create("/api/v1/order-reservations/" + response.id());
      return ResponseEntity.created(location).body(response);
    }
    return ResponseEntity.ok(response);
  }
}
