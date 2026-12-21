package com.ssafy.market.meta.dto.response;

import java.util.Map;

public record FieldDefinitionResponse(
    String fieldKey,
    String label,
    String valueType,
    boolean required,
    String sourceField,
    Map<String, Object> validation,
    int displayOrder) {}
