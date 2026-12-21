package com.ssafy.market.trade.domain;

import java.util.Optional;

public enum TradeType {
  GIVEAWAY,
  USED;

  public static Optional<TradeType> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    return switch (raw.trim()) {
      case "GIVEAWAY" -> Optional.of(GIVEAWAY);
      case "USED" -> Optional.of(USED);
      default -> Optional.empty();
    };
  }
}
