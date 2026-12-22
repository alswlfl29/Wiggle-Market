package com.ssafy.market.order.external;

import java.time.LocalDateTime;

public record TossCancelResult(
    TossCancelOutcome outcome, LocalDateTime cancelledAtUtc, String providerErrorCode) {

  public static TossCancelResult cancelled(LocalDateTime cancelledAtUtc) {
    return new TossCancelResult(TossCancelOutcome.CANCELLED, cancelledAtUtc, null);
  }

  public static TossCancelResult rejected(String providerErrorCode) {
    return new TossCancelResult(TossCancelOutcome.REJECTED, null, providerErrorCode);
  }

  public static TossCancelResult unknown(String providerErrorCode) {
    return new TossCancelResult(TossCancelOutcome.UNKNOWN, null, providerErrorCode);
  }
}
