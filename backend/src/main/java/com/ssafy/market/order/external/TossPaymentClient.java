package com.ssafy.market.order.external;

public interface TossPaymentClient {

  TossConfirmResult confirmPayment(TossConfirmCommand command);
}
