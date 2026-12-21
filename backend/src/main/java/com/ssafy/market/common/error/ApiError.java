package com.ssafy.market.common.error;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record ApiError(
    String code,
    String message,
    List<FieldErrorItem> fields,
    ErrorAction action,
    Map<String, Object> context) {

  public ApiError {
    fields = fields == null ? List.of() : List.copyOf(fields);
    action = action == null ? ErrorAction.NONE : action;
    context =
        context == null || context.isEmpty()
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(context));
  }
}
