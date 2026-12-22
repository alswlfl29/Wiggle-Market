package com.ssafy.market.order.external;

public record TossCancelCommand(
    String paymentKey,
    String orderNumber,
    long cancelAmount,
    String cancelReason,
    String idempotencyKey) {

  @Override
  public String toString() {
    return "TossCancelCommand{orderNumber='"
        + orderNumber
        + "', cancelAmount="
        + cancelAmount
        + "}";
  }
}
