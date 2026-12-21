package com.ssafy.market.auth.domain;

import java.util.Optional;

public enum AuthFlow {
  MEMBER,
  SELLER;

  public static Optional<AuthFlow> parse(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    return switch (raw.trim()) {
      case "MEMBER" -> Optional.of(MEMBER);
      case "SELLER" -> Optional.of(SELLER);
      default -> Optional.empty();
    };
  }
}
