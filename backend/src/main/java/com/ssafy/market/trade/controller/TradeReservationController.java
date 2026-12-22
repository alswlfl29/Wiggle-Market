package com.ssafy.market.trade.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.trade.dto.request.TradeReservationConfirmRequest;
import com.ssafy.market.trade.dto.response.TradeReservationActionResponse;
import com.ssafy.market.trade.dto.response.TradeReservationConfirmResponse;
import com.ssafy.market.trade.service.TradeReservationConfirmResult;
import com.ssafy.market.trade.service.TradeReservationService;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!bootstrap")
@RequireRole(MemberRole.MEMBER)
@RequiredArgsConstructor
public class TradeReservationController {

  private final TradeReservationService tradeReservationService;

  @PostMapping("/trade-posts/{postId}/reservations")
  public ResponseEntity<TradeReservationConfirmResponse> confirmReservation(
      @PathVariable("postId") String postId,
      @RequestBody(required = false) TradeReservationConfirmRequest body,
      HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    TradeReservationConfirmResult result =
        tradeReservationService.confirmReservation(member, postId, body);
    TradeReservationConfirmResponse response = result.response();
    if (result.created()) {
      URI location =
          URI.create(
              "/api/v1/trade-posts/"
                  + response.reservation().postId()
                  + "/reservations/"
                  + response.reservation().id());
      return ResponseEntity.created(location).body(response);
    }
    return ResponseEntity.ok(response);
  }

  @PostMapping("/trade-reservations/{reservationId}/cancel")
  public ResponseEntity<TradeReservationActionResponse> cancelReservation(
      @PathVariable("reservationId") String reservationId, HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return ResponseEntity.ok(tradeReservationService.cancelReservation(member, reservationId));
  }

  @PostMapping("/trade-reservations/{reservationId}/complete")
  public ResponseEntity<TradeReservationActionResponse> completeReservation(
      @PathVariable("reservationId") String reservationId, HttpServletRequest request) {
    AuthenticatedMember member = requireAuthenticatedMember(request);
    return ResponseEntity.ok(tradeReservationService.completeReservation(member, reservationId));
  }

  private AuthenticatedMember requireAuthenticatedMember(HttpServletRequest request) {
    Object attribute = request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE);
    if (attribute instanceof AuthenticatedMember member) {
      return member;
    }
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
