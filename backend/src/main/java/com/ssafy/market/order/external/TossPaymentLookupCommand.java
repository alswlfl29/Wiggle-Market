package com.ssafy.market.order.external;

public record TossPaymentLookupCommand(String paymentKey, String orderNumber, long amount) {

  @Override
  public String toString() {
    return "TossPaymentLookupCommand{orderNumber='" + orderNumber + "', amount=" + amount + "}";
  }
}
