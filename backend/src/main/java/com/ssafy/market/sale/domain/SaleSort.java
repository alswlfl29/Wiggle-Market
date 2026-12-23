package com.ssafy.market.sale.domain;

import java.util.Optional;

public enum SaleSort {
  DEFAULT,
  STARTS_ASC,
  STARTS_DESC;

  public static Optional<SaleSort> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.of(STARTS_ASC);
    }
    return switch (raw.trim()) {
      case "DEFAULT" -> Optional.of(DEFAULT);
      case "STARTS_ASC" -> Optional.of(STARTS_ASC);
      case "STARTS_DESC" -> Optional.of(STARTS_DESC);
      default -> Optional.empty();
    };
  }
}
