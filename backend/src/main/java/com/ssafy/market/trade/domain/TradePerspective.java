package com.ssafy.market.trade.domain;

import java.util.Optional;

public enum TradePerspective {
  AUTHOR,
  PARTNER;

  public static Optional<TradePerspective> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    return switch (raw.trim()) {
      case "AUTHOR" -> Optional.of(AUTHOR);
      case "PARTNER" -> Optional.of(PARTNER);
      default -> Optional.empty();
    };
  }
}
