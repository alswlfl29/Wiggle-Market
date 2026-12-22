package com.ssafy.market.order.external;

public interface TossPaymentClient {

  TossConfirmResult confirmPayment(TossConfirmCommand command);

  TossPaymentLookupResult lookupPayment(TossPaymentLookupCommand command);

  TossCancelResult cancelPayment(TossCancelCommand command);
}
