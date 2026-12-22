package com.ssafy.market.order.external;

public record TossConfirmCommand(
    String paymentKey, String orderNumber, long amount, String idempotencyKey) {

  @Override
  public String toString() {
    return "TossConfirmCommand{orderNumber='"
        + orderNumber
        + "', amount="
        + amount
        + ", idempotencyKey='"
        + idempotencyKey
        + "'}";
  }
}
