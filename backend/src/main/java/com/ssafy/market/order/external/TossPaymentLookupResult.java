package com.ssafy.market.order.external;

import java.time.LocalDateTime;

public record TossPaymentLookupResult(
    TossPaymentLookupOutcome outcome,
    String paymentKey,
    LocalDateTime approvedAtUtc,
    LocalDateTime cancelledAtUtc,
    String providerErrorCode) {

  public static TossPaymentLookupResult approved(String paymentKey, LocalDateTime approvedAtUtc) {
    return new TossPaymentLookupResult(
        TossPaymentLookupOutcome.APPROVED, paymentKey, approvedAtUtc, null, null);
  }

  public static TossPaymentLookupResult cancelled(
      String paymentKey, LocalDateTime approvedAtUtc, LocalDateTime cancelledAtUtc) {
    return new TossPaymentLookupResult(
        TossPaymentLookupOutcome.CANCELLED, paymentKey, approvedAtUtc, cancelledAtUtc, null);
  }

  public static TossPaymentLookupResult notApproved(String providerErrorCode) {
    return new TossPaymentLookupResult(
        TossPaymentLookupOutcome.NOT_APPROVED, null, null, null, providerErrorCode);
  }

  public static TossPaymentLookupResult unknown(String providerErrorCode) {
    return new TossPaymentLookupResult(
        TossPaymentLookupOutcome.UNKNOWN, null, null, null, providerErrorCode);
  }
}
