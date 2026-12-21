package com.ssafy.market.meta.domain;

public record CategoryProductField(
    Long id,
    Long categoryId,
    String fieldKey,
    String label,
    FieldValueType valueType,
    boolean required,
    String sourceField,
    String validationJson,
    int displayOrder) {}
