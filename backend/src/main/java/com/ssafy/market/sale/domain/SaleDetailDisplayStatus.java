package com.ssafy.market.sale.domain;

import java.time.LocalDateTime;

/**
 * 티켓팅 판매 표시 상태.
 *
 * <p>우선순위: 제한(RESTRICTED) → 종료(ENDED) → 예정(SCHEDULED) → 품절(SOLD_OUT) → 판매 중(ON_SALE).
 */
public enum SaleDetailDisplayStatus {
  RESTRICTED,
  ENDED,
  SCHEDULED,
  SOLD_OUT,
  ON_SALE;

  public static SaleDetailDisplayStatus resolve(
      boolean restricted,
      LocalDateTime startsAt,
      LocalDateTime endsAt,
      int remainingQuantity,
      LocalDateTime now) {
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
