package com.ssafy.market.sale.domain;

import java.util.Optional;

public enum SellerQuestionFilter {
  ALL,
  HAS_WAITING,
  HAS_ANSWERED;

  public static Optional<SellerQuestionFilter> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.of(ALL);
    }
    return switch (raw.trim()) {
      case "ALL" -> Optional.of(ALL);
      case "HAS_WAITING" -> Optional.of(HAS_WAITING);
      case "HAS_ANSWERED" -> Optional.of(HAS_ANSWERED);
      default -> Optional.empty();
    };
  }
}
