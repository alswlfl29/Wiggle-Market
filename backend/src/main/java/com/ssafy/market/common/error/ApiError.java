package com.ssafy.market.common.error;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record ApiError(
    @JsonProperty("code") String code,
    @JsonProperty("message") String message,
    @JsonProperty("fields") List<FieldErrorItem> fields,
    @JsonProperty("action") ErrorAction action,
    @JsonProperty("context") Map<String, Object> context) {

  public ApiError {
    fields = fields == null ? List.of() : List.copyOf(fields);
    action = action == null ? ErrorAction.NONE : action;
    context =
        context == null || context.isEmpty()
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(context));
  }
}
