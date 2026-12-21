package com.ssafy.market.meta.domain;

public enum FieldValueType {
  TEXT,
  NUMBER,
  DATE,
  MONTH,
  SELECT;

  public static FieldValueType fromCodeOrNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return FieldValueType.valueOf(value.trim());
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }
}
