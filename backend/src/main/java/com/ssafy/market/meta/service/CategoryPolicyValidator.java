package com.ssafy.market.meta.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.domain.CategoryCertificationType;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.meta.domain.CategoryProductField;
import com.ssafy.market.meta.domain.CertificationType;
import com.ssafy.market.meta.domain.DatePrecision;
import com.ssafy.market.meta.domain.FieldValueType;
import com.ssafy.market.meta.domain.ParsedFieldDefinition;
import com.ssafy.market.meta.domain.ProductPolicySubmission;
import com.ssafy.market.meta.domain.ValidatedCategoryPolicy;
import com.ssafy.market.meta.error.MetaErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class CategoryPolicyValidator {

  private static final Set<String> ALLOWED_PRODUCT_SOURCE_FIELDS =
      Set.of(
          "name",
          "model_name",
          "derivative_model",
          "seller_sku",
          "brand",
          "manufacturer",
          "manufactured_on",
          "quality_assurance");

  private static final Set<String> ALLOWED_NOTICE_SOURCE_FIELDS =
      Set.of(
          "name",
          "model_name",
          "derivative_model",
          "seller_sku",
          "brand",
          "manufacturer",
          "manufactured_on",
          "certification_type",
          "certification_number",
          "quality_assurance");

  private static final Set<String> ALWAYS_REQUIRED_DB_COLUMNS =
      Set.of("name", "quality_assurance", "certification_type");

  private static final Pattern ISO_DAY_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
  private static final Pattern ISO_MONTH_PATTERN = Pattern.compile("^\\d{4}-\\d{2}$");

  private final JsonMapper jsonMapper;

  public ValidatedCategoryPolicy validateDefinition(
      Category category,
      List<CategoryProductField> rawProductFields,
      List<CategoryNoticeField> rawNoticeFields,
      List<CategoryCertificationType> rawCertificationTypes) {
    if (category == null || category.parentId() == null) {
      throw new ApiException(
          MetaErrorCode.CATEGORY_POLICY_INVALID, "대분류가 아닌 하위 품목만 등록 정책을 조회할 수 있습니다.");
    }

    List<ParsedFieldDefinition> productFields = parseProductFields(rawProductFields);
    NoticeParseResult noticeResult = parseNoticeFields(rawNoticeFields);
    List<CategoryCertificationType> certificationTypes =
        validateCertificationTypes(rawCertificationTypes);

    List<String> incompleteReasons = new ArrayList<>();
    if (productFields.isEmpty()) {
      incompleteReasons.add("PRODUCT_FIELDS_MISSING");
    }
    if (noticeResult.fields().isEmpty() || noticeResult.noticeGroupCode() == null) {
      incompleteReasons.add("NOTICE_FIELDS_MISSING");
    }
    if (certificationTypes.isEmpty()) {
      incompleteReasons.add("CERTIFICATION_TYPES_MISSING");
    } else {
      boolean hasRegistrablePath =
          certificationTypes.stream().anyMatch(CategoryCertificationType::isRegistrablePath);
      if (!hasRegistrablePath) {
        incompleteReasons.add("NO_REGISTRABLE_CERTIFICATION_PATH");
      }
      boolean requiresModelMatch =
          certificationTypes.stream().anyMatch(CategoryCertificationType::matchRequired);
      if (requiresModelMatch && !hasRequiredSourceField(productFields, "model_name")) {
        incompleteReasons.add("REQUIRED_MODEL_NAME_DEFINITION_MISSING");
      }
    }

    boolean policyReady = incompleteReasons.isEmpty();
    return new ValidatedCategoryPolicy(
        category,
        List.copyOf(productFields),
        noticeResult.noticeGroupCode(),
        List.copyOf(noticeResult.fields()),
        List.copyOf(certificationTypes),
        policyReady,
        List.copyOf(incompleteReasons));
  }

  public void assertRegistrationReady(ValidatedCategoryPolicy policy) {
    if (policy == null || !policy.policyReady()) {
      throw new ApiException(
          MetaErrorCode.CATEGORY_POLICY_INVALID, "등록 정책이 준비되지 않은 품목입니다. 검증된 품목을 선택해 주세요.");
    }
  }

  public void validateSubmission(
      ValidatedCategoryPolicy policy, ProductPolicySubmission submission) {
    assertRegistrationReady(policy);
    if (submission == null) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "상품 정책 입력값을 확인해 주세요.");
    }

    Map<String, Object> baseFields =
        submission.baseFields() == null ? Map.of() : submission.baseFields();
    Map<String, Object> attributeValues =
        submission.attributeValues() == null ? Map.of() : submission.attributeValues();
    Map<String, Object> noticeValues =
        submission.noticeValues() == null ? Map.of() : submission.noticeValues();

    List<FieldErrorItem> errors = new ArrayList<>();

    validateAllowedJsonKeys(
        attributeValues,
        policy.allowedAttributeKeys(),
        policy.productSourceFields(),
        "attribute_values",
        errors);
    validateAllowedJsonKeys(
        noticeValues,
        policy.allowedNoticeKeys(),
        policy.noticeSourceFields(),
        "notice_values",
        errors);

    for (ParsedFieldDefinition field : policy.productFields()) {
      String errorField =
          field.usesJsonStorage() ? "attribute_values." + field.fieldKey() : field.sourceField();
      Object value =
          field.usesJsonStorage()
              ? attributeValues.get(field.fieldKey())
              : baseFields.get(field.sourceField());
      validateFieldValue(field, value, errorField, submission.manufactureDatePrecision(), errors);
    }

    for (ParsedFieldDefinition field : policy.noticeFields()) {
      String errorField =
          field.usesJsonStorage() ? "notice_values." + field.fieldKey() : field.sourceField();
      Object value =
          field.usesJsonStorage()
              ? noticeValues.get(field.fieldKey())
              : baseFields.get(field.sourceField());
      validateFieldValue(field, value, errorField, submission.manufactureDatePrecision(), errors);
    }

    CategoryCertificationType certPolicy =
        policy.findCertificationType(submission.certificationType()).orElse(null);
    if (certPolicy == null || !certPolicy.isRegistrablePath()) {
      throw new ApiException(MetaErrorCode.CATEGORY_POLICY_INVALID, "해당 품목에서 등록할 수 없는 인증 유형입니다.");
    }
    if (certPolicy.numberRequired() && isBlankValue(submission.certificationNumber())) {
      errors.add(new FieldErrorItem("certification_number", "REQUIRED", "인증번호는 필수입니다."));
    }

    if (!errors.isEmpty()) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "품목별 입력 정책을 확인해 주세요.", errors);
    }
  }

  private List<ParsedFieldDefinition> parseProductFields(List<CategoryProductField> rawFields) {
    if (rawFields == null || rawFields.isEmpty()) {
      return List.of();
    }
    Set<String> seenKeys = new HashSet<>();
    Set<String> seenSourceFields = new HashSet<>();
    List<ParsedFieldDefinition> result = new ArrayList<>(rawFields.size());

    for (CategoryProductField raw : rawFields) {
      ParsedFieldDefinition parsed =
          parseSingleField(
              raw.fieldKey(),
              raw.label(),
              raw.valueType(),
              raw.required(),
              raw.sourceField(),
              raw.validationJson(),
              raw.displayOrder(),
              ALLOWED_PRODUCT_SOURCE_FIELDS,
              seenKeys,
              seenSourceFields);
      result.add(parsed);
    }
    checkJsonKeyVsSourceFieldConflict(result);
    return result;
  }

  private NoticeParseResult parseNoticeFields(List<CategoryNoticeField> rawFields) {
    if (rawFields == null || rawFields.isEmpty()) {
      return new NoticeParseResult(null, List.of());
    }
    String groupCode = null;
    Set<String> seenKeys = new HashSet<>();
    Set<String> seenSourceFields = new HashSet<>();
    List<ParsedFieldDefinition> result = new ArrayList<>(rawFields.size());

    for (CategoryNoticeField raw : rawFields) {
      String currentGroup = normalizeBlankToNull(raw.noticeGroupCode());
      if (currentGroup == null) {
        throw invalidPolicy("고시 상품군 코드가 비어 있습니다.");
      }
      if (groupCode == null) {
        groupCode = currentGroup;
      } else if (!groupCode.equals(currentGroup)) {
        throw invalidPolicy("하나의 품목에 서로 다른 고시 상품군 코드가 혼재되어 있습니다.");
      }

      ParsedFieldDefinition parsed =
          parseSingleField(
              raw.fieldKey(),
              raw.label(),
              raw.valueType(),
              raw.required(),
              raw.sourceField(),
              raw.validationJson(),
              raw.displayOrder(),
              ALLOWED_NOTICE_SOURCE_FIELDS,
              seenKeys,
              seenSourceFields);
      result.add(parsed);
    }
    checkJsonKeyVsSourceFieldConflict(result);
    return new NoticeParseResult(groupCode, result);
  }

  private ParsedFieldDefinition parseSingleField(
      String rawFieldKey,
      String rawLabel,
      FieldValueType valueType,
      boolean required,
      String rawSourceField,
      String validationJson,
      int displayOrder,
      Set<String> allowedSourceFields,
      Set<String> seenKeys,
      Set<String> seenSourceFields) {
    String fieldKey = normalizeBlankToNull(rawFieldKey);
    String label = normalizeBlankToNull(rawLabel);
    if (fieldKey == null || label == null || valueType == null || displayOrder < 0) {
      throw invalidPolicy("필드 정의의 필수 메타데이터가 누락되었거나 올바르지 않습니다.");
    }
    if (!seenKeys.add(fieldKey)) {
      throw invalidPolicy("중복된 field_key 정의가 존재합니다: " + fieldKey);
    }

    String sourceField = normalizeBlankToNull(rawSourceField);
    if (sourceField != null) {
      if (!allowedSourceFields.contains(sourceField)) {
        throw invalidPolicy("허용되지 않은 source_field 정의입니다: " + sourceField);
      }
      if (!seenSourceFields.add(sourceField)) {
        throw invalidPolicy("중복된 source_field 정의가 존재합니다: " + sourceField);
      }
      if (ALWAYS_REQUIRED_DB_COLUMNS.contains(sourceField) && !required) {
        throw invalidPolicy("DB 필수 컬럼은 선택 입력으로 설정할 수 없습니다: " + sourceField);
      }
      if ("manufactured_on".equals(sourceField)
          && valueType != FieldValueType.DATE
          && valueType != FieldValueType.MONTH) {
        throw invalidPolicy("제조일자(manufactured_on)는 DATE 또는 MONTH 타입만 허용됩니다.");
      }
    }

    ParsedValidation parsedValidation =
        parseValidationJson(fieldKey, valueType, sourceField, validationJson);

    return new ParsedFieldDefinition(
        fieldKey,
        label,
        valueType,
        required,
        sourceField,
        parsedValidation.asMap(),
        parsedValidation.maxLength(),
        parsedValidation.min(),
        parsedValidation.max(),
        parsedValidation.options(),
        parsedValidation.datePrecision(),
        displayOrder);
  }

  private void checkJsonKeyVsSourceFieldConflict(List<ParsedFieldDefinition> fields) {
    Set<String> sourceFields = new HashSet<>();
    for (ParsedFieldDefinition field : fields) {
      if (field.sourceField() != null) {
        sourceFields.add(field.sourceField());
      }
    }
    for (ParsedFieldDefinition field : fields) {
      if (field.usesJsonStorage() && sourceFields.contains(field.fieldKey())) {
        throw invalidPolicy("source_field 기본 컬럼과 JSON field_key가 충돌합니다: " + field.fieldKey());
      }
    }
  }

  private ParsedValidation parseValidationJson(
      String fieldKey, FieldValueType valueType, String sourceField, String rawJson) {
    if (rawJson == null || rawJson.isBlank()) {
      throw invalidPolicy("validation_json이 비어 있습니다: " + fieldKey);
    }
    JsonNode root;
    try {
      root = jsonMapper.readTree(rawJson);
    } catch (JacksonException ex) {
      throw invalidPolicy("validation_json 파싱에 실패했습니다: " + fieldKey);
    }
    if (root == null || !root.isObject()) {
      throw invalidPolicy("validation_json은 JSON 객체여야 합니다: " + fieldKey);
    }

    Set<String> keys = new HashSet<>();
    root.propertyNames().forEach(keys::add);

    return switch (valueType) {
      case TEXT -> parseTextValidation(fieldKey, root, keys);
      case NUMBER -> parseNumberValidation(fieldKey, root, keys);
      case DATE -> parseDateValidation(fieldKey, sourceField, root, keys, DatePrecision.DAY);
      case MONTH -> parseDateValidation(fieldKey, sourceField, root, keys, DatePrecision.MONTH);
      case SELECT -> parseSelectValidation(fieldKey, root, keys);
    };
  }

  private ParsedValidation parseTextValidation(String fieldKey, JsonNode root, Set<String> keys) {
    ensureOnlyAllowedKeys(fieldKey, keys, Set.of("max_length"));
    Map<String, Object> map = new LinkedHashMap<>();
    Integer maxLength = null;
    if (root.has("max_length")) {
      JsonNode node = root.get("max_length");
      if (!node.isIntegralNumber() || node.intValue() <= 0) {
        throw invalidPolicy("TEXT max_length는 양의 정수여야 합니다: " + fieldKey);
      }
      maxLength = node.intValue();
      map.put("max_length", maxLength);
    }
    return new ParsedValidation(
        Collections.unmodifiableMap(map), maxLength, null, null, List.of(), null);
  }

  private ParsedValidation parseNumberValidation(String fieldKey, JsonNode root, Set<String> keys) {
    ensureOnlyAllowedKeys(fieldKey, keys, Set.of("min", "max"));
    Map<String, Object> map = new LinkedHashMap<>();
    BigDecimal min = null;
    BigDecimal max = null;
    if (root.has("min")) {
      JsonNode node = root.get("min");
      if (!node.isNumber()) {
        throw invalidPolicy("NUMBER min은 숫자여야 합니다: " + fieldKey);
      }
      min = node.decimalValue();
      map.put("min", toJsonNumber(node));
    }
    if (root.has("max")) {
      JsonNode node = root.get("max");
      if (!node.isNumber()) {
        throw invalidPolicy("NUMBER max는 숫자여야 합니다: " + fieldKey);
      }
      max = node.decimalValue();
      map.put("max", toJsonNumber(node));
    }
    if (min != null && max != null && min.compareTo(max) > 0) {
      throw invalidPolicy("NUMBER min은 max보다 클 수 없습니다: " + fieldKey);
    }
    return new ParsedValidation(Collections.unmodifiableMap(map), null, min, max, List.of(), null);
  }

  private ParsedValidation parseDateValidation(
      String fieldKey,
      String sourceField,
      JsonNode root,
      Set<String> keys,
      DatePrecision expectedPrecision) {
    ensureOnlyAllowedKeys(fieldKey, keys, Set.of("date_precision"));
    DatePrecision precision;
    if (root.has("date_precision")) {
      JsonNode node = root.get("date_precision");
      if (!node.isString()) {
        throw invalidPolicy("date_precision은 문자열이어야 합니다: " + fieldKey);
      }
      precision = DatePrecision.fromCodeOrNull(node.stringValue());
      if (precision != expectedPrecision) {
        throw invalidPolicy(
            "value_type("
                + expectedPrecision
                + ")과 date_precision("
                + node.stringValue()
                + ")이 일치하지 않습니다: "
                + fieldKey);
      }
    } else if ("manufactured_on".equals(sourceField)) {
      throw invalidPolicy("제조일자(manufactured_on)는 validation_json에 date_precision이 필수입니다.");
    } else {
      precision = expectedPrecision;
    }
    Map<String, Object> map = Map.of("date_precision", precision.name());
    return new ParsedValidation(map, null, null, null, List.of(), precision);
  }

  private ParsedValidation parseSelectValidation(String fieldKey, JsonNode root, Set<String> keys) {
    ensureOnlyAllowedKeys(fieldKey, keys, Set.of("options"));
    if (!root.has("options") || !root.get("options").isArray()) {
      throw invalidPolicy("SELECT 필드는 options 배열이 필수입니다: " + fieldKey);
    }
    JsonNode arrayNode = root.get("options");
    List<String> options = new ArrayList<>();
    Set<String> uniqueOptions = new HashSet<>();
    for (JsonNode item : arrayNode) {
      if (!item.isString()) {
        throw invalidPolicy("SELECT options 요소는 문자열이어야 합니다: " + fieldKey);
      }
      String option = normalizeBlankToNull(item.stringValue());
      if (option == null || !uniqueOptions.add(option)) {
        throw invalidPolicy("SELECT options에 공백 또는 중복 값이 있습니다: " + fieldKey);
      }
      options.add(option);
    }
    if (options.isEmpty()) {
      throw invalidPolicy("SELECT options는 1개 이상이어야 합니다: " + fieldKey);
    }
    List<String> immutableOptions = List.copyOf(options);
    return new ParsedValidation(
        Map.of("options", immutableOptions), null, null, null, immutableOptions, null);
  }

  private List<CategoryCertificationType> validateCertificationTypes(
      List<CategoryCertificationType> rawTypes) {
    if (rawTypes == null || rawTypes.isEmpty()) {
      return List.of();
    }
    EnumSet<CertificationType> seen = EnumSet.noneOf(CertificationType.class);
    for (CategoryCertificationType item : rawTypes) {
      if (item == null || item.certificationType() == null) {
        throw invalidPolicy("인증 유형 정의가 올바르지 않습니다.");
      }
      if (!seen.add(item.certificationType())) {
        throw invalidPolicy("중복된 인증 유형 정의가 존재합니다: " + item.certificationType());
      }
      if (item.guidance() == null || item.guidance().isBlank()) {
        throw invalidPolicy("인증 유형 안내 문구가 비어 있습니다: " + item.certificationType());
      }
      if (item.certificationType() == CertificationType.NOT_APPLICABLE
          && (item.numberRequired() || item.lookupSupported())) {
        throw invalidPolicy("NOT_APPLICABLE 유형에는 인증번호 필수 또는 조회 지원을 설정할 수 없습니다.");
      }
      if (item.lookupSupported() && !item.numberRequired()) {
        throw invalidPolicy("공식 조회 지원 인증 유형은 인증번호 입력이 필수여야 합니다: " + item.certificationType());
      }
    }
    return rawTypes;
  }

  private void validateAllowedJsonKeys(
      Map<String, Object> values,
      Set<String> allowedKeys,
      Set<String> reservedSourceFields,
      String prefix,
      List<FieldErrorItem> errors) {
    for (String key : values.keySet()) {
      if (reservedSourceFields.contains(key)) {
        errors.add(
            new FieldErrorItem(
                prefix + "." + key,
                "SOURCE_FIELD_CONFLICT",
                "기본 컬럼(source_field)으로 관리되는 값은 JSON 속성에 중복 저장할 수 없습니다."));
      } else if (!allowedKeys.contains(key)) {
        errors.add(
            new FieldErrorItem(
                prefix + "." + key, "UNSUPPORTED_FIELD_KEY", "해당 품목에서 허용되지 않은 키입니다."));
      }
    }
  }

  private void validateFieldValue(
      ParsedFieldDefinition field,
      Object value,
      String errorField,
      DatePrecision submittedManufacturePrecision,
      List<FieldErrorItem> errors) {
    boolean empty = isBlankValue(value);
    if (empty) {
      if (field.required()) {
        errors.add(new FieldErrorItem(errorField, "REQUIRED", field.label() + " 항목은 필수입니다."));
      }
      return;
    }

    switch (field.valueType()) {
      case TEXT -> {
        if (!(value instanceof String text)) {
          errors.add(
              new FieldErrorItem(errorField, "INVALID_TYPE", field.label() + " 항목은 문자열이어야 합니다."));
          return;
        }
        String trimmed = text.trim();
        if (field.maxLength() != null
            && trimmed.codePointCount(0, trimmed.length()) > field.maxLength()) {
          errors.add(
              new FieldErrorItem(
                  errorField,
                  "MAX_LENGTH_EXCEEDED",
                  field.label() + " 항목은 " + field.maxLength() + "자 이하로 입력해 주세요."));
        }
      }
      case NUMBER -> {
        BigDecimal number = toBigDecimalOrNull(value);
        if (number == null) {
          errors.add(
              new FieldErrorItem(errorField, "INVALID_TYPE", field.label() + " 항목은 숫자여야 합니다."));
          return;
        }
        if (field.min() != null && number.compareTo(field.min()) < 0) {
          errors.add(
              new FieldErrorItem(
                  errorField,
                  "MIN_EXCEEDED",
                  field.label() + " 항목은 " + field.min() + " 이상이어야 합니다."));
        }
        if (field.max() != null && number.compareTo(field.max()) > 0) {
          errors.add(
              new FieldErrorItem(
                  errorField,
                  "MAX_EXCEEDED",
                  field.label() + " 항목은 " + field.max() + " 이하여야 합니다."));
        }
      }
      case SELECT -> {
        if (!(value instanceof String selected) || !field.options().contains(selected.trim())) {
          errors.add(
              new FieldErrorItem(
                  errorField, "INVALID_OPTION", field.label() + " 항목의 선택지가 올바르지 않습니다."));
        }
      }
      case DATE -> {
        if ("manufactured_on".equals(field.sourceField())
            && submittedManufacturePrecision != null
            && submittedManufacturePrecision != DatePrecision.DAY) {
          errors.add(
              new FieldErrorItem(
                  "manufacture_date_precision",
                  "INVALID_DATE_PRECISION",
                  "해당 품목의 제조일자 단위는 DAY입니다."));
        }
        if (!isValidIsoDay(value)) {
          errors.add(
              new FieldErrorItem(
                  errorField, "INVALID_DATE_FORMAT", field.label() + " 항목은 YYYY-MM-DD 형식이어야 합니다."));
        }
      }
      case MONTH -> {
        if ("manufactured_on".equals(field.sourceField())
            && submittedManufacturePrecision != null
            && submittedManufacturePrecision != DatePrecision.MONTH) {
          errors.add(
              new FieldErrorItem(
                  "manufacture_date_precision",
                  "INVALID_DATE_PRECISION",
                  "해당 품목의 제조일자 단위는 MONTH입니다."));
        }
        if (!isValidIsoMonthOrFirstDay(value)) {
          errors.add(
              new FieldErrorItem(
                  errorField,
                  "INVALID_MONTH_FORMAT",
                  field.label() + " 항목은 YYYY-MM(또는 월 1일 YYYY-MM-01) 형식이어야 합니다."));
        }
      }
    }
  }

  private boolean hasRequiredSourceField(
      List<ParsedFieldDefinition> fields, String targetSourceField) {
    return fields.stream()
        .anyMatch(field -> targetSourceField.equals(field.sourceField()) && field.required());
  }

  private void ensureOnlyAllowedKeys(
      String fieldKey, Set<String> actualKeys, Set<String> allowedKeys) {
    for (String key : actualKeys) {
      if (!allowedKeys.contains(key)) {
        throw invalidPolicy("허용되지 않은 validation_json 키가 포함되어 있습니다(" + fieldKey + "): " + key);
      }
    }
  }

  private Object toJsonNumber(JsonNode node) {
    if (node.isIntegralNumber()) {
      return node.longValue();
    }
    return node.decimalValue();
  }

  private boolean isBlankValue(Object value) {
    if (value == null) {
      return true;
    }
    if (value instanceof String str) {
      return str.trim().isEmpty();
    }
    return false;
  }

  private BigDecimal toBigDecimalOrNull(Object value) {
    if (value instanceof BigDecimal decimal) {
      return decimal;
    }
    if (value instanceof Number number) {
      return new BigDecimal(number.toString());
    }
    if (value instanceof String str) {
      try {
        return new BigDecimal(str.trim());
      } catch (NumberFormatException ex) {
        return null;
      }
    }
    return null;
  }

  private boolean isValidIsoDay(Object value) {
    if (value instanceof LocalDate) {
      return true;
    }
    if (!(value instanceof String str)) {
      return false;
    }
    String trimmed = str.trim();
    if (!ISO_DAY_PATTERN.matcher(trimmed).matches()) {
      return false;
    }
    try {
      LocalDate.parse(trimmed);
      return true;
    } catch (DateTimeParseException ex) {
      return false;
    }
  }

  private boolean isValidIsoMonthOrFirstDay(Object value) {
    if (value instanceof YearMonth) {
      return true;
    }
    if (value instanceof LocalDate date) {
      return date.getDayOfMonth() == 1;
    }
    if (!(value instanceof String str)) {
      return false;
    }
    String trimmed = str.trim();
    if (ISO_MONTH_PATTERN.matcher(trimmed).matches()) {
      try {
        YearMonth.parse(trimmed);
        return true;
      } catch (DateTimeParseException ex) {
        return false;
      }
    }
    if (ISO_DAY_PATTERN.matcher(trimmed).matches()) {
      try {
        LocalDate parsed = LocalDate.parse(trimmed);
        return parsed.getDayOfMonth() == 1;
      } catch (DateTimeParseException ex) {
        return false;
      }
    }
    return false;
  }

  private String normalizeBlankToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private ApiException invalidPolicy(String message) {
    return new ApiException(MetaErrorCode.CATEGORY_POLICY_INVALID, message);
  }

  private record NoticeParseResult(String noticeGroupCode, List<ParsedFieldDefinition> fields) {}

  private record ParsedValidation(
      Map<String, Object> asMap,
      Integer maxLength,
      BigDecimal min,
      BigDecimal max,
      List<String> options,
      DatePrecision datePrecision) {}
}
