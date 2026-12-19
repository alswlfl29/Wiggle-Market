package com.ssafy.market.common.error;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class ApiException extends RuntimeException {

  private final ErrorCode errorCode;
  private final List<FieldErrorItem> fields;
  private final ErrorAction action;
  private final Map<String, Object> context;

  public ApiException(ErrorCode errorCode) {
    this(errorCode, errorCode.defaultMessage(), List.of(), errorCode.defaultAction(), Map.of());
  }

  public ApiException(ErrorCode errorCode, String message) {
    this(errorCode, message, List.of(), errorCode.defaultAction(), Map.of());
  }

  public ApiException(ErrorCode errorCode, String message, List<FieldErrorItem> fields) {
    this(errorCode, message, fields, errorCode.defaultAction(), Map.of());
  }

  public ApiException(
      ErrorCode errorCode,
      String message,
      List<FieldErrorItem> fields,
      ErrorAction action,
      Map<String, Object> context) {
    super(message != null && !message.isBlank() ? message : errorCode.defaultMessage());
    this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
    this.fields = fields == null ? List.of() : List.copyOf(fields);
    this.action = action == null ? errorCode.defaultAction() : action;
    this.context =
        context == null || context.isEmpty()
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(context));
  }

  public ErrorCode errorCode() {
    return errorCode;
  }

  public List<FieldErrorItem> fields() {
    return fields;
  }

  public ErrorAction action() {
    return action;
  }

  public Map<String, Object> context() {
    return context;
  }
}
