package com.ssafy.market.common.error;

import com.ssafy.market.common.logging.SensitiveDataMasker;
import com.ssafy.market.common.response.ApiMeta;
import com.ssafy.market.common.web.RequestContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
  private static final String APP_PACKAGE_PREFIX = "com.ssafy.market.";

  private final Clock clock;

  @ExceptionHandler(ApiException.class)
  public ResponseEntity<ApiErrorResponse> handleApiException(
      ApiException ex, HttpServletRequest request) {
    ErrorCode errorCode = ex.errorCode();
    if (errorCode.httpStatus().is5xxServerError()) {
      logServerError(request, errorCode, ex);
    } else {
      logClientError(request, errorCode, ex);
    }
    String safeMessage = SensitiveDataMasker.mask(ex.getMessage());
    return buildResponse(request, errorCode, safeMessage, ex.fields(), ex.action(), ex.context());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiErrorResponse> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex, HttpServletRequest request) {
    List<FieldErrorItem> fields = new ArrayList<>();
    for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
      fields.add(
          new FieldErrorItem(
              toSnakeCase(fieldError.getField()),
              mapValidationCode(fieldError.getCode()),
              safeValidationMessage(fieldError.getDefaultMessage())));
    }
    logClientError(request, CommonErrorCode.INVALID_INPUT, ex);
    return buildResponse(request, CommonErrorCode.INVALID_INPUT, fields);
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  public ResponseEntity<ApiErrorResponse> handleHandlerMethodValidation(
      HandlerMethodValidationException ex, HttpServletRequest request) {
    List<FieldErrorItem> fields = new ArrayList<>();
    ex.getParameterValidationResults()
        .forEach(result -> {
          String paramName = result.getMethodParameter().getParameterName();
          String fieldName = paramName != null ? toSnakeCase(paramName) : "parameter";
          for (MessageSourceResolvable error : result.getResolvableErrors()) {
            String code =
                error.getCodes() != null && error.getCodes().length > 0
                    ? mapValidationCode(error.getCodes()[error.getCodes().length - 1])
                    : "INVALID_VALUE";
            fields.add(
                new FieldErrorItem(
                    fieldName, code, safeValidationMessage(error.getDefaultMessage())));
          }
        });
    logClientError(request, CommonErrorCode.INVALID_INPUT, ex);
    return buildResponse(request, CommonErrorCode.INVALID_INPUT, fields);
  }

  @ExceptionHandler(ConstraintViolationException.class)
  public ResponseEntity<ApiErrorResponse> handleConstraintViolation(
      ConstraintViolationException ex, HttpServletRequest request) {
    List<FieldErrorItem> fields = new ArrayList<>();
    for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
      String path = violation.getPropertyPath().toString();
      int lastDot = path.lastIndexOf('.');
      String leaf = lastDot >= 0 ? path.substring(lastDot + 1) : path;
      String annotationName =
          violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
      fields.add(
          new FieldErrorItem(
              toSnakeCase(leaf),
              mapValidationCode(annotationName),
              safeValidationMessage(violation.getMessage())));
    }
    logClientError(request, CommonErrorCode.INVALID_INPUT, ex);
    return buildResponse(request, CommonErrorCode.INVALID_INPUT, fields);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ApiErrorResponse> handleMessageNotReadable(
      HttpMessageNotReadableException ex, HttpServletRequest request) {
    Throwable cause = ex.getCause();
    if (cause instanceof UnrecognizedPropertyException unrecognized) {
      String field = unrecognized.getPropertyName();
      List<FieldErrorItem> fields =
          field != null && !field.isBlank()
              ? List.of(new FieldErrorItem(field, "UNKNOWN_FIELD", "허용되지 않은 필드입니다."))
              : List.of();
      logClientError(request, CommonErrorCode.UNKNOWN_FIELD, ex);
      return buildResponse(request, CommonErrorCode.UNKNOWN_FIELD, fields);
    }
    if (cause instanceof InvalidFormatException invalidFormat) {
      String field = extractFieldPath(invalidFormat);
      List<FieldErrorItem> fields =
          field != null
              ? List.of(new FieldErrorItem(field, "INVALID_FORMAT", "형식이 올바르지 않습니다."))
              : List.of();
      logClientError(request, CommonErrorCode.INVALID_INPUT, ex);
      return buildResponse(
          request,
          CommonErrorCode.INVALID_INPUT,
          "요청 본문 형식이 올바르지 않습니다.",
          fields,
          ErrorAction.EDIT_INPUT,
          Map.of());
    }
    if (cause instanceof MismatchedInputException mismatched) {
      String field = extractFieldPath(mismatched);
      List<FieldErrorItem> fields =
          field != null
              ? List.of(new FieldErrorItem(field, "INVALID_VALUE", "입력 형식이 올바르지 않습니다."))
              : List.of();
      logClientError(request, CommonErrorCode.INVALID_INPUT, ex);
      return buildResponse(
          request,
          CommonErrorCode.INVALID_INPUT,
          "요청 본문 형식이 올바르지 않습니다.",
          fields,
          ErrorAction.EDIT_INPUT,
          Map.of());
    }
    logClientError(request, CommonErrorCode.INVALID_INPUT, ex);
    return buildResponse(
        request,
        CommonErrorCode.INVALID_INPUT,
        "요청 본문 형식이 올바르지 않습니다.",
        List.of(),
        ErrorAction.EDIT_INPUT,
        Map.of());
  }

  @ExceptionHandler(MissingServletRequestParameterException.class)
  public ResponseEntity<ApiErrorResponse> handleMissingParam(
      MissingServletRequestParameterException ex, HttpServletRequest request) {
    List<FieldErrorItem> fields =
        List.of(new FieldErrorItem(toSnakeCase(ex.getParameterName()), "REQUIRED", "필수 입력값입니다."));
    logClientError(request, CommonErrorCode.INVALID_INPUT, ex);
    return buildResponse(request, CommonErrorCode.INVALID_INPUT, fields);
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ApiErrorResponse> handleTypeMismatch(
      MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
    List<FieldErrorItem> fields =
        List.of(new FieldErrorItem(toSnakeCase(ex.getName()), "INVALID_FORMAT", "형식이 올바르지 않습니다."));
    logClientError(request, CommonErrorCode.INVALID_INPUT, ex);
    return buildResponse(request, CommonErrorCode.INVALID_INPUT, fields);
  }

  @ExceptionHandler(MissingRequestHeaderException.class)
  public ResponseEntity<ApiErrorResponse> handleMissingHeader(
      MissingRequestHeaderException ex, HttpServletRequest request) {
    List<FieldErrorItem> fields =
        List.of(new FieldErrorItem(ex.getHeaderName(), "REQUIRED", "필수 헤더가 누락되었습니다."));
    logClientError(request, CommonErrorCode.INVALID_INPUT, ex);
    return buildResponse(request, CommonErrorCode.INVALID_INPUT, fields);
  }

  @ExceptionHandler(ServletRequestBindingException.class)
  public ResponseEntity<ApiErrorResponse> handleBindingException(
      ServletRequestBindingException ex, HttpServletRequest request) {
    logClientError(request, CommonErrorCode.INVALID_INPUT, ex);
    return buildResponse(request, CommonErrorCode.INVALID_INPUT, List.of());
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  public ResponseEntity<ApiErrorResponse> handleUnsupportedMediaType(
      HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
    logClientError(request, CommonErrorCode.UNSUPPORTED_MEDIA_TYPE, ex);
    return buildResponse(request, CommonErrorCode.UNSUPPORTED_MEDIA_TYPE, List.of());
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  public ResponseEntity<ApiErrorResponse> handleMaxUploadSizeExceeded(
      MaxUploadSizeExceededException ex, HttpServletRequest request) {
    logClientError(request, CommonErrorCode.FILE_TOO_LARGE, ex);
    return buildResponse(request, CommonErrorCode.FILE_TOO_LARGE, List.of());
  }

  @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
  public ResponseEntity<ApiErrorResponse> handleNotFound(Exception ex, HttpServletRequest request) {
    logClientError(request, CommonErrorCode.RESOURCE_NOT_FOUND, ex);
    return buildResponse(request, CommonErrorCode.RESOURCE_NOT_FOUND, List.of());
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  public ResponseEntity<ApiErrorResponse> handleMethodNotAllowed(
      HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
    logClientError(request, CommonErrorCode.METHOD_NOT_ALLOWED, ex);
    return buildResponse(request, CommonErrorCode.METHOD_NOT_ALLOWED, List.of());
  }

  @ExceptionHandler({AsyncRequestNotUsableException.class, AsyncRequestTimeoutException.class})
  public void handleAsyncDisconnect(Exception ex, HttpServletRequest request) {
    log.debug(
        "Async request closed: requestId={}, method={}, path={}, exception={}",
        RequestContext.resolveRequestId(request),
        request.getMethod(),
        request.getRequestURI(),
        ex.getClass().getSimpleName());
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiErrorResponse> handleUnexpectedException(
      Exception ex, HttpServletRequest request) {
    logServerError(request, CommonErrorCode.INTERNAL_ERROR, ex);
    return buildResponse(request, CommonErrorCode.INTERNAL_ERROR, List.of());
  }

  private ResponseEntity<ApiErrorResponse> buildResponse(
      HttpServletRequest request, ErrorCode errorCode, List<FieldErrorItem> fields) {
    return buildResponse(
        request,
        errorCode,
        errorCode.defaultMessage(),
        fields,
        errorCode.defaultAction(),
        Map.of());
  }

  private ResponseEntity<ApiErrorResponse> buildResponse(
      HttpServletRequest request,
      ErrorCode errorCode,
      String message,
      List<FieldErrorItem> fields,
      ErrorAction action,
      Map<String, Object> context) {
    ApiMeta meta = ApiMeta.from(request, clock);
    ApiError error = new ApiError(errorCode.code(), message, fields, action, context);
    return ResponseEntity.status(errorCode.httpStatus())
        .contentType(MediaType.APPLICATION_JSON)
        .header(RequestContext.REQUEST_ID_HEADER, meta.requestId())
        .body(ApiErrorResponse.of(error, meta));
  }

  private void logClientError(HttpServletRequest request, ErrorCode errorCode, Exception ex) {
    log.warn(
        "API client error: requestId={}, method={}, path={}, status={}, code={}, exception={}",
        RequestContext.resolveRequestId(request),
        request.getMethod(),
        request.getRequestURI(),
        errorCode.httpStatus().value(),
        errorCode.code(),
        ex.getClass().getSimpleName());
  }

  private void logServerError(HttpServletRequest request, ErrorCode errorCode, Exception ex) {
    log.error(
        "API internal error: requestId={}, method={}, path={}, status={}, code={}, exception={},"
            + " origin={}, summary={}",
        RequestContext.resolveRequestId(request),
        request.getMethod(),
        request.getRequestURI(),
        errorCode.httpStatus().value(),
        errorCode.code(),
        ex.getClass().getSimpleName(),
        findAppOrigin(ex),
        safeMaskedSummary(ex));
  }

  private String findAppOrigin(Throwable ex) {
    for (StackTraceElement element : ex.getStackTrace()) {
      if (element.getClassName().startsWith(APP_PACKAGE_PREFIX)) {
        return element.getClassName()
            + "."
            + element.getMethodName()
            + ":"
            + element.getLineNumber();
      }
    }
    return "unknown";
  }

  private String safeMaskedSummary(Throwable ex) {
    String message = ex.getMessage();
    if (message == null || message.isBlank()) {
      return "none";
    }
    String masked = SensitiveDataMasker.mask(message).replace('\r', ' ').replace('\n', ' ');
    return masked.length() > 200 ? masked.substring(0, 200) + "..." : masked;
  }

  private String extractFieldPath(MismatchedInputException ex) {
    if (ex.getPath() == null || ex.getPath().isEmpty()) {
      return null;
    }
    StringBuilder pathBuilder = new StringBuilder();
    for (var ref : ex.getPath()) {
      if (ref.getPropertyName() != null) {
        if (!pathBuilder.isEmpty()) {
          pathBuilder.append('.');
        }
        pathBuilder.append(toSnakeCase(ref.getPropertyName()));
      } else if (ref.getIndex() >= 0) {
        pathBuilder.append('[').append(ref.getIndex()).append(']');
      }
    }
    return pathBuilder.isEmpty() ? null : pathBuilder.toString();
  }

  private String mapValidationCode(String rawCode) {
    if (rawCode == null || rawCode.isBlank()) {
      return "INVALID_VALUE";
    }
    return switch (rawCode) {
      case "NotNull", "NotBlank", "NotEmpty" -> "REQUIRED";
      case "Email", "Pattern" -> "INVALID_FORMAT";
      case "Size", "Length" -> "INVALID_LENGTH";
      case "Min",
          "Max",
          "Positive",
          "PositiveOrZero",
          "Negative",
          "Range",
          "DecimalMin",
          "DecimalMax" ->
          "OUT_OF_RANGE";
      default -> rawCode.toUpperCase(Locale.ROOT);
    };
  }

  private String safeValidationMessage(String message) {
    if (message == null || message.isBlank()) {
      return "입력값이 올바르지 않습니다.";
    }
    return SensitiveDataMasker.mask(message);
  }

  private String toSnakeCase(String field) {
    if (field == null || field.isEmpty()) {
      return field;
    }
    StringBuilder result = new StringBuilder(field.length() + 4);
    for (int i = 0; i < field.length(); i++) {
      char ch = field.charAt(i);
      if (Character.isUpperCase(ch)) {
        if (i > 0 && field.charAt(i - 1) != '.' && field.charAt(i - 1) != '_') {
          result.append('_');
        }
        result.append(Character.toLowerCase(ch));
      } else {
        result.append(ch);
      }
    }
    return result.toString();
  }
}
