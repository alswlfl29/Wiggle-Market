package com.ssafy.market.sale.domain;

import java.time.Instant;
import java.util.Optional;

public enum SaleDisplayStatus {
  RESTRICTED,
  ENDED,
  SCHEDULED,
  SOLD_OUT,
  ON_SALE;

  public static Optional<SaleDisplayStatus> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    return switch (raw.trim()) {
      case "RESTRICTED" -> Optional.of(RESTRICTED);
      case "ENDED" -> Optional.of(ENDED);
      case "SCHEDULED" -> Optional.of(SCHEDULED);
      case "SOLD_OUT" -> Optional.of(SOLD_OUT);
      case "ON_SALE" -> Optional.of(ON_SALE);
      default -> Optional.empty();
    };
  }

  /**
   * 판매 표시 상태 우선순위: 제한(RESTRICTED) → 종료(ENDED) → 예정(SCHEDULED) → 품절(SOLD_OUT) → 판매 중(ON_SALE). 시작 시각
   * 포함, 종료 시각 미포함 기준.
   */
  public static SaleDisplayStatus resolve(
      boolean restricted, Instant startsAt, Instant endsAt, int remainingQuantity, Instant now) {
    if (restricted) {
      return RESTRICTED;
    }
    if (!now.isBefore(endsAt)) {
      return ENDED;
    }
    if (now.isBefore(startsAt)) {
      return SCHEDULED;
    }
    if (remainingQuantity <= 0) {
      return SOLD_OUT;
    }
    return ON_SALE;
  }
}
