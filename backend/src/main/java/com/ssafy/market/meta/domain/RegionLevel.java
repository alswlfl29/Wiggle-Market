package com.ssafy.market.meta.domain;

public enum RegionLevel {
  SIDO,
  SIGUNGU,
  DONG;

  public static RegionLevel fromCodeOrNull(String raw) {
    if (raw == null) {
      return null;
    }
    String normalized = raw.trim();
    for (RegionLevel level : values()) {
      if (level.name().equals(normalized)) {
        return level;
      }
    }
    return null;
  }

  public boolean isSelectableActivityLevel() {
    return this == SIGUNGU || this == DONG;
  }
}
