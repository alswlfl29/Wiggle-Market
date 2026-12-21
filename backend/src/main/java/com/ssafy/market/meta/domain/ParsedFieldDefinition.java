package com.ssafy.market.meta.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record ParsedFieldDefinition(
    String fieldKey,
    String label,
    FieldValueType valueType,
    boolean required,
    String sourceField,
    Map<String, Object> validation,
    Integer maxLength,
    BigDecimal min,
    BigDecimal max,
    List<String> options,
    DatePrecision datePrecision,
    int displayOrder) {

  public boolean usesJsonStorage() {
    return sourceField == null;
  }
}
