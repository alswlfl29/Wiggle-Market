package com.ssafy.market.order.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.order.dto.request.ConfirmPaymentRequest;
import com.ssafy.market.order.dto.request.CreateOrderRequest;
import com.ssafy.market.order.dto.request.PaymentInterruptionRequest;
import com.ssafy.market.order.dto.response.OrderDetailResponse;
import com.ssafy.market.order.dto.response.OrderResultResponse;
import com.ssafy.market.order.dto.response.PaymentSessionResponse;
import com.ssafy.market.order.service.OrderPaymentResult;
import com.ssafy.market.order.service.OrderPaymentService;
import com.ssafy.market.order.service.OrderResult;
import com.ssafy.market.order.service.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders")
@Profile("!bootstrap")
@RequiredArgsConstructor
public class OrderController {

  private final OrderService orderService;
  private final OrderPaymentService orderPaymentService;

  @PostMapping
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<OrderResultResponse> createOrder(
      @Valid @RequestBody CreateOrderRequest request, HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    OrderResult result = orderService.createOrder(member.id(), request);
    if (result.created()) {
      URI location = URI.create("/api/v1/orders/" + result.response().order().id());
      return ResponseEntity.created(location).body(result.response());
    }
    return ResponseEntity.ok(result.response());
  }

  @GetMapping("/by-request/{client_request_id}")
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<OrderResultResponse> getOrderByClientRequestId(
      @PathVariable("client_request_id") String clientRequestId, HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    OrderResultResponse response =
        orderService.getOrderByClientRequestId(member.id(), clientRequestId);
    return ResponseEntity.ok(response);
  }

  @GetMapping("/{order_id}")
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<OrderDetailResponse> getMyOrderDetail(
      @PathVariable("order_id") String orderId, HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    OrderDetailResponse response = orderService.getMyOrderDetail(member.id(), orderId);
    return ResponseEntity.ok(response);
  }

  @GetMapping("/{order_id}/payment-session")
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<PaymentSessionResponse> getPaymentSession(
      @PathVariable("order_id") String orderId, HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    PaymentSessionResponse response = orderPaymentService.getPaymentSession(member.id(), orderId);
    return ResponseEntity.ok(response);
  }

  @PostMapping("/{order_id}/payment-confirmation")
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<OrderResultResponse> confirmPayment(
      @PathVariable("order_id") String orderId,
      @Valid @RequestBody ConfirmPaymentRequest request,
      HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    OrderPaymentResult result = orderPaymentService.confirmPayment(member.id(), orderId, request);
    if (result.pending()) {
      return ResponseEntity.accepted().body(result.response());
    }
    return ResponseEntity.ok(result.response());
  }

  @PostMapping("/{order_id}/payment-interruption")
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<OrderResultResponse> handlePaymentInterruption(
      @PathVariable("order_id") String orderId,
      @Valid @RequestBody(required = false) PaymentInterruptionRequest request,
      HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    OrderPaymentResult result =
        orderPaymentService.handlePaymentInterruption(member.id(), orderId, request);
    if (result.pending()) {
      return ResponseEntity.accepted().body(result.response());
    }
    return ResponseEntity.ok(result.response());
  }

  @PostMapping("/{order_id}/payment-result")
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<OrderResultResponse> recheckPaymentResult(
      @PathVariable("order_id") String orderId, HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    OrderPaymentResult result = orderPaymentService.recheckPaymentResult(member.id(), orderId);
    if (result.pending()) {
      return ResponseEntity.accepted().body(result.response());
    }
    return ResponseEntity.ok(result.response());
  }

  @PostMapping("/{order_id}/cancellation")
  @RequireRole(MemberRole.MEMBER)
  public ResponseEntity<OrderResultResponse> cancelOrder(
      @PathVariable("order_id") String orderId, HttpServletRequest httpRequest) {
    AuthenticatedMember member = requireAuthenticatedMember(httpRequest);
    OrderPaymentResult result = orderPaymentService.cancelOrder(member.id(), orderId);
    if (result.pending()) {
      return ResponseEntity.accepted().body(result.response());
    }
    return ResponseEntity.ok(result.response());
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
