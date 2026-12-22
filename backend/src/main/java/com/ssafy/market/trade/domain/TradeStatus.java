package com.ssafy.market.trade.domain;

import java.util.Optional;

public enum TradeStatus {
  AVAILABLE,
  RESERVED,
  COMPLETED;

  public static Optional<TradeStatus> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    return switch (raw.trim()) {
      case "AVAILABLE" -> Optional.of(AVAILABLE);
      case "RESERVED" -> Optional.of(RESERVED);
      case "COMPLETED" -> Optional.of(COMPLETED);
      default -> Optional.empty();
    };
  }
}
