package com.ssafy.market.file.domain;

import com.ssafy.market.auth.security.MemberRole;
import java.util.Optional;

public enum FilePurpose {
  TRADE_IMAGE,
  PRODUCT_GALLERY,
  PRODUCT_BODY;

  public boolean isAllowedFor(MemberRole role) {
    if (role == null) {
      return false;
    }
    return switch (role) {
      case MEMBER -> this == TRADE_IMAGE;
      case SELLER -> this == PRODUCT_GALLERY || this == PRODUCT_BODY;
      case ADMIN -> false;
    };
  }

  public static Optional<FilePurpose> parse(String raw) {
    if (raw == null) {
      return Optional.empty();
    }
    String trimmed = raw.trim();
    if (trimmed.isEmpty()) {
      return Optional.empty();
    }
    for (FilePurpose value : values()) {
      if (value.name().equals(trimmed)) {
        return Optional.of(value);
      }
    }
    return Optional.empty();
  }
}
