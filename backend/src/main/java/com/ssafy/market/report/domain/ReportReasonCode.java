package com.ssafy.market.report.domain;

import java.util.Optional;

public enum ReportReasonCode {
  NO_SHOW,
  CONDITION_MISMATCH,
  ADVANCE_PAYMENT,
  PERSONAL_DATA,
  OTHER;

  public static Optional<ReportReasonCode> fromRaw(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    try {
      return Optional.of(ReportReasonCode.valueOf(raw));
    } catch (IllegalArgumentException ex) {
      return Optional.empty();
    }
  }
}
