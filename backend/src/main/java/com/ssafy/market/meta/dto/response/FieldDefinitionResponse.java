package com.ssafy.market.meta.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

public record FieldDefinitionResponse(
    @JsonProperty("field_key") String fieldKey,
    @JsonProperty("label") String label,
    @JsonProperty("value_type") String valueType,
    @JsonProperty("required") boolean required,
    @JsonProperty("source_field") String sourceField,
    @JsonProperty("validation") Map<String, Object> validation,
    @JsonProperty("display_order") int displayOrder) {}
