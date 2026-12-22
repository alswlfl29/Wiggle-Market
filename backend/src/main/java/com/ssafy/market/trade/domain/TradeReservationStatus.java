package com.ssafy.market.trade.domain;

import java.util.Optional;

public enum TradeReservationStatus {
  RESERVED,
  CANCELLED,
  COMPLETED;

  public static Optional<TradeReservationStatus> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    return switch (raw.trim()) {
      case "RESERVED" -> Optional.of(RESERVED);
      case "CANCELLED" -> Optional.of(CANCELLED);
      case "COMPLETED" -> Optional.of(COMPLETED);
      default -> Optional.empty();
    };
  }
}
