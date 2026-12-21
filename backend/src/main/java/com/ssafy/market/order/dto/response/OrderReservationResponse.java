package com.ssafy.market.order.dto.response;

import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.order.domain.OrderReservation;
import java.time.ZoneOffset;

public record OrderReservationResponse(
    String id, String saleId, int quantity, String state, String createdAt, String expiresAt) {

  public static OrderReservationResponse from(OrderReservation reservation) {
    return new OrderReservationResponse(
        String.valueOf(reservation.id()),
        String.valueOf(reservation.saleId()),
        reservation.quantity(),
        reservation.state().name(),
        ServerTime.format(reservation.createdAt().toInstant(ZoneOffset.UTC)),
        ServerTime.format(reservation.expiresAt().toInstant(ZoneOffset.UTC)));
  }
}
