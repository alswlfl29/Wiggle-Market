package com.ssafy.market.meta.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.domain.CategoryCertificationType;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.meta.domain.CategoryProductField;
import com.ssafy.market.meta.domain.CertificationType;
import com.ssafy.market.meta.domain.DatePrecision;
import com.ssafy.market.meta.domain.FieldValueType;
import com.ssafy.market.meta.domain.ProductPolicySubmission;
import com.ssafy.market.meta.domain.ValidatedCategoryPolicy;
import com.ssafy.market.meta.error.MetaErrorCode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CategoryPolicyValidatorTest {

  private static final Category TOP_CATEGORY = new Category(1L, null, "MOBILITY", "외출·이동", 1);
  private static final Category STROLLER = new Category(101L, 1L, "STROLLER", "유모차", 1);
  private static final Category CAR_SEAT = new Category(102L, 1L, "CAR_SEAT", "카시트", 2);
  private static final Category UNVERIFIED = new Category(201L, 2L, "FEEDING_BOTTLE", "젖병·젖꼭지", 1);

  private final CategoryPolicyValidator validator =
      new CategoryPolicyValidator(JsonMapper.builder().build());

  @Test
  void validatesVerifiedStrollerPolicyWithMonthPrecisionAndSelectAndNumberRules() {
    ValidatedCategoryPolicy policy =
        validator.validateDefinition(
            STROLLER,
            verifiedStrollerProductFields(),
            verifiedNoticeFields(101L),
            List.of(strollerCert()));

    assertThat(policy.policyReady()).isTrue();
    assertThat(policy.noticeGroupCode()).isEqualTo("INFANT_GOODS");
    assertThat(policy.allowedAttributeKeys()).containsExactly("folding_type", "max_load_kg");
    assertThat(policy.allowedNoticeKeys()).containsExactly("country_of_origin", "release_month");
    assertThat(policy.manufactureDatePrecision()).contains(DatePrecision.MONTH);
  }

  @Test
  void marksIncompleteOrUnregistrableCategoryAsPolicyReadyFalseAndBlocksRegistration() {
    // 1. 고시·인증 누락 품목
    ValidatedCategoryPolicy missingAll =
        validator.validateDefinition(UNVERIFIED, List.of(), List.of(), List.of());
    assertThat(missingAll.policyReady()).isFalse();
    assertThat(missingAll.noticeGroupCode()).isNull();
    assertThatThrownBy(() -> validator.assertRegistrationReady(missingAll))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);

    // 2. lookup_supported=false & allow_unsupported=false (미검증 조합)
    CategoryCertificationType unsupportedBlocked =
        new CategoryCertificationType(
            201L,
            CertificationType.SUPPLIER_CONFORMITY,
            false,
            false,
            false,
            false,
            false,
            "미지원 안내");
    ValidatedCategoryPolicy unregistrableCert =
        validator.validateDefinition(
            UNVERIFIED,
            verifiedStrollerProductFields(),
            verifiedNoticeFields(201L),
            List.of(unsupportedBlocked));
    assertThat(unregistrableCert.policyReady()).isFalse();

    // 3. match_required=true인데 model_name 필수 정의 누락
    List<CategoryProductField> optionalModelFields =
        List.of(
            new CategoryProductField(
                1L,
                101L,
                "model_name",
                "모델명",
                FieldValueType.TEXT,
                false,
                "model_name",
                "{\"max_length\":200}",
                1));
    ValidatedCategoryPolicy missingRequiredModel =
        validator.validateDefinition(
            STROLLER, optionalModelFields, verifiedNoticeFields(101L), List.of(strollerCert()));
    assertThat(missingRequiredModel.policyReady()).isFalse();
  }

  @Test
  void rejectsTopLevelCategoryAndInvalidSourceFieldAndConflictingDefinitions() {
    // 대분류 거부
    assertThatThrownBy(
            () -> validator.validateDefinition(TOP_CATEGORY, List.of(), List.of(), List.of()))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);

    // 허용되지 않은 source_field (JSON 경로 등) 거부
    List<CategoryProductField> invalidSource =
        List.of(
            new CategoryProductField(
                1L,
                101L,
                "material",
                "재질",
                FieldValueType.TEXT,
                true,
                "attribute_values.material",
                "{\"max_length\":100}",
                1));
    assertThatThrownBy(() ->
            validator.validateDefinition(
                STROLLER, invalidSource, verifiedNoticeFields(101L), List.of(strollerCert())))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);

    // 동일 source_field 중복 거부
    List<CategoryProductField> duplicateSource =
        List.of(
            new CategoryProductField(
                1L,
                101L,
                "model_name",
                "모델명",
                FieldValueType.TEXT,
                true,
                "model_name",
                "{\"max_length\":200}",
                1),
            new CategoryProductField(
                2L,
                101L,
                "model_alias",
                "모델별칭",
                FieldValueType.TEXT,
                false,
                "model_name",
                "{\"max_length\":200}",
                2));
    assertThatThrownBy(() ->
            validator.validateDefinition(
                STROLLER, duplicateSource, verifiedNoticeFields(101L), List.of(strollerCert())))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);

    // source_field 기본 컬럼명과 JSON field_key 충돌 거부
    List<CategoryProductField> jsonConflict =
        List.of(
            new CategoryProductField(
                1L,
                101L,
                "model_key",
                "모델명",
                FieldValueType.TEXT,
                true,
                "model_name",
                "{\"max_length\":200}",
                1),
            new CategoryProductField(
                2L,
                101L,
                "model_name",
                "중복키",
                FieldValueType.TEXT,
                false,
                null,
                "{\"max_length\":100}",
                2));
    assertThatThrownBy(() ->
            validator.validateDefinition(
                STROLLER, jsonConflict, verifiedNoticeFields(101L), List.of(strollerCert())))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);

    // DB 필수 컬럼(quality_assurance)을 required=false로 설정 거부
    List<CategoryNoticeField> optionalDbRequired =
        List.of(
            new CategoryNoticeField(
                1L,
                101L,
                "INFANT_GOODS",
                "quality_assurance",
                "품질보증",
                FieldValueType.TEXT,
                false,
                "quality_assurance",
                "{\"max_length\":2000}",
                1));
    assertThatThrownBy(() ->
            validator.validateDefinition(
                STROLLER,
                verifiedStrollerProductFields(),
                optionalDbRequired,
                List.of(strollerCert())))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);
  }

  @Test
  void rejectsInvalidDatePrecisionAndValidationJsonConstraints() {
    // DATE 타입에 MONTH date_precision 불일치
    List<CategoryProductField> mismatchedDatePrecision =
        List.of(
            new CategoryProductField(
                1L,
                102L,
                "model_name",
                "모델명",
                FieldValueType.TEXT,
                true,
                "model_name",
                "{\"max_length\":200}",
                1),
            new CategoryProductField(
                2L,
                102L,
                "manufactured_on",
                "제조일자",
                FieldValueType.DATE,
                false,
                "manufactured_on",
                "{\"date_precision\":\"MONTH\"}",
                2));
    assertThatThrownBy(() ->
            validator.validateDefinition(
                CAR_SEAT,
                mismatchedDatePrecision,
                verifiedNoticeFields(102L),
                List.of(carSeatCert())))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);

    // TEXT에 허용되지 않은 validation 키(min) 포함
    List<CategoryProductField> wrongValidationKey =
        List.of(
            new CategoryProductField(
                1L,
                101L,
                "model_name",
                "모델명",
                FieldValueType.TEXT,
                true,
                "model_name",
                "{\"min\":1}",
                1));
    assertThatThrownBy(() ->
            validator.validateDefinition(
                STROLLER, wrongValidationKey, verifiedNoticeFields(101L), List.of(strollerCert())))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);

    // SELECT options 누락
    List<CategoryProductField> missingSelectOptions =
        List.of(
            new CategoryProductField(
                1L, 101L, "folding_type", "접이 방식", FieldValueType.SELECT, false, null, "{}", 1));
    assertThatThrownBy(() ->
            validator.validateDefinition(
                STROLLER,
                missingSelectOptions,
                verifiedNoticeFields(101L),
                List.of(strollerCert())))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);
  }

  @Test
  void validatesProductSubmissionAllowedKeysDatePrecisionRangesAndOptions() {
    ValidatedCategoryPolicy strollerPolicy =
        validator.validateDefinition(
            STROLLER,
            verifiedStrollerProductFields(),
            verifiedNoticeFields(101L),
            List.of(strollerCert()));

    // 정상 제출 (MONTH 정밀도)
    ProductPolicySubmission validSubmission =
        new ProductPolicySubmission(
            Map.of(
                "name", "꼬물 디럭스 유모차",
                "model_name", "WM-ST-01",
                "manufactured_on", "2026-03-01",
                "certification_type", "SAFETY_CONFIRMATION",
                "certification_number", "CB132R070-4001",
                "quality_assurance", "소비자분쟁해결기준에 따름"),
            DatePrecision.MONTH,
            Map.of("folding_type", "원터치", "max_load_kg", 22),
            Map.of("country_of_origin", "대한민국", "release_month", "2026-02"),
            CertificationType.SAFETY_CONFIRMATION,
            "CB132R070-4001");
    validator.validateSubmission(strollerPolicy, validSubmission);

    // 1. source_field 중복 키 + 미허용 키 + 날짜 단위 불일치(DAY / 15일) + 범위 초과 + 잘못된 선택지
    ProductPolicySubmission invalidSubmission =
        new ProductPolicySubmission(
            Map.of(
                "name", "꼬물 디럭스 유모차",
                "model_name", "WM-ST-01",
                "manufactured_on", "2026-03-15",
                "certification_type", "SAFETY_CONFIRMATION",
                "certification_number", "CB132R070-4001",
                "quality_assurance", "소비자분쟁해결기준에 따름"),
            DatePrecision.DAY,
            Map.of(
                "model_name", "중복불가",
                "unknown_attr", "미허용",
                "folding_type", "없는옵션",
                "max_load_kg", 99),
            Map.of("name", "중복불가", "country_of_origin", "대한민국", "release_month", "2026-02-10"),
            CertificationType.SAFETY_CONFIRMATION,
            "CB132R070-4001");

    assertThatThrownBy(() -> validator.validateSubmission(strollerPolicy, invalidSubmission))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
          assertThat(apiEx.fields())
              .extracting(field -> field.field() + ":" + field.code())
              .contains(
                  "attribute_values.model_name:SOURCE_FIELD_CONFLICT",
                  "attribute_values.unknown_attr:UNSUPPORTED_FIELD_KEY",
                  "notice_values.name:SOURCE_FIELD_CONFLICT",
                  "manufacture_date_precision:INVALID_DATE_PRECISION",
                  "manufactured_on:INVALID_MONTH_FORMAT",
                  "attribute_values.folding_type:INVALID_OPTION",
                  "attribute_values.max_load_kg:MAX_EXCEEDED",
                  "notice_values.release_month:INVALID_MONTH_FORMAT");
        });
  }

  private List<CategoryProductField> verifiedStrollerProductFields() {
    return List.of(
        new CategoryProductField(
            1L,
            101L,
            "model_name",
            "모델명",
            FieldValueType.TEXT,
            true,
            "model_name",
            "{\"max_length\":200}",
            1),
        new CategoryProductField(
            2L,
            101L,
            "manufactured_on",
            "제조년월",
            FieldValueType.MONTH,
            false,
            "manufactured_on",
            "{\"date_precision\":\"MONTH\"}",
            2),
        new CategoryProductField(
            3L,
            101L,
            "folding_type",
            "접이 방식",
            FieldValueType.SELECT,
            false,
            null,
            "{\"options\":[\"원터치\",\"양손\"]}",
            3),
        new CategoryProductField(
            4L,
            101L,
            "max_load_kg",
            "권장 최대 하중(kg)",
            FieldValueType.NUMBER,
            false,
            null,
            "{\"min\":1,\"max\":50}",
            4));
  }

  private List<CategoryNoticeField> verifiedNoticeFields(Long categoryId) {
    return List.of(
        new CategoryNoticeField(
            1L,
            categoryId,
            "INFANT_GOODS",
            "name",
            "품명",
            FieldValueType.TEXT,
            true,
            "name",
            "{\"max_length\":100}",
            1),
        new CategoryNoticeField(
            2L,
            categoryId,
            "INFANT_GOODS",
            "certification_type",
            "인증 유형",
            FieldValueType.TEXT,
            true,
            "certification_type",
            "{\"max_length\":80}",
            2),
        new CategoryNoticeField(
            3L,
            categoryId,
            "INFANT_GOODS",
            "quality_assurance",
            "품질보증",
            FieldValueType.TEXT,
            true,
            "quality_assurance",
            "{\"max_length\":2000}",
            3),
        new CategoryNoticeField(
            4L,
            categoryId,
            "INFANT_GOODS",
            "country_of_origin",
            "제조국",
            FieldValueType.TEXT,
            true,
            null,
            "{\"max_length\":100}",
            4),
        new CategoryNoticeField(
            5L,
            categoryId,
            "INFANT_GOODS",
            "release_month",
            "동일모델 출시년월",
            FieldValueType.MONTH,
            true,
            null,
            "{\"date_precision\":\"MONTH\"}",
            5));
  }

  private CategoryCertificationType strollerCert() {
    return new CategoryCertificationType(
        101L,
        CertificationType.SAFETY_CONFIRMATION,
        true,
        true,
        false,
        false,
        true,
        "해당 제품의 안전확인 신고번호와 공식 모델명을 입력하세요.");
  }

  private CategoryCertificationType carSeatCert() {
    return new CategoryCertificationType(
        102L,
        CertificationType.SAFETY_CERTIFICATION,
        true,
        true,
        false,
        false,
        true,
        "해당 제품의 안전인증번호와 공식 모델명을 입력하세요.");
  }
}
