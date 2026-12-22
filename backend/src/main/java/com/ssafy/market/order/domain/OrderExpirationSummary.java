package com.ssafy.market.order.domain;

public record OrderExpirationSummary(int expiredReservations, int expiredOrders) {

  public int totalExpired() {
    return expiredReservations + expiredOrders;
  }
}
