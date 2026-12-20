package com.ssafy.market.meta.domain;

public record CategoryNoticeField(
    Long id,
    Long categoryId,
    String noticeGroupCode,
    String fieldKey,
    String label,
    FieldValueType valueType,
    boolean required,
    String sourceField,
    String validationJson,
    int displayOrder) {}
