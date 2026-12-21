package com.ssafy.market.trade.domain;

import java.util.Optional;

public enum TradeSort {
  LATEST,
  PRICE_ASC;

  public static Optional<TradeSort> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.of(LATEST);
    }
    return switch (raw.trim()) {
      case "LATEST" -> Optional.of(LATEST);
      case "PRICE_ASC" -> Optional.of(PRICE_ASC);
      default -> Optional.empty();
    };
  }
}
