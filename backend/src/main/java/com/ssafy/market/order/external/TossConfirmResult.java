package com.ssafy.market.order.external;

import java.time.LocalDateTime;

public record TossConfirmResult(
    TossConfirmOutcome outcome, LocalDateTime approvedAtUtc, String providerErrorCode) {

  public static TossConfirmResult approved(LocalDateTime approvedAtUtc) {
    return new TossConfirmResult(TossConfirmOutcome.APPROVED, approvedAtUtc, null);
  }

  public static TossConfirmResult rejected(String providerErrorCode) {
    return new TossConfirmResult(TossConfirmOutcome.REJECTED, null, providerErrorCode);
  }

  public static TossConfirmResult unknown(String providerErrorCode) {
    return new TossConfirmResult(TossConfirmOutcome.UNKNOWN, null, providerErrorCode);
  }
}
