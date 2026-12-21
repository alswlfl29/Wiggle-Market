package com.ssafy.market.meta.domain;

public enum DatePrecision {
  DAY,
  MONTH;

  public static DatePrecision fromCodeOrNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return DatePrecision.valueOf(value.trim());
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }
}
