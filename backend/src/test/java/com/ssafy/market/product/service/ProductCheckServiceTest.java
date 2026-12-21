package com.ssafy.market.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.domain.CategoryCertificationType;
import com.ssafy.market.meta.domain.CertificationType;
import com.ssafy.market.meta.domain.FieldValueType;
import com.ssafy.market.meta.domain.ParsedFieldDefinition;
import com.ssafy.market.meta.domain.ValidatedCategoryPolicy;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.service.CategoryPolicyService;
import com.ssafy.market.meta.service.CategoryPolicyValidator;
import com.ssafy.market.product.dto.request.ProductCheckRequest;
import com.ssafy.market.product.dto.response.ProductCertificationCheckResponse;
import com.ssafy.market.product.dto.response.ProductCheckAssessmentResponse;
import com.ssafy.market.product.dto.response.ProductRecallCheckResponse;
import com.ssafy.market.product.external.SafetyKoreaApiResult;
import com.ssafy.market.product.external.SafetyKoreaClient;
import com.ssafy.market.product.external.SafetyKoreaStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class ProductCheckServiceTest {

  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-21T01:00:00Z"), ZoneOffset.UTC);
  private static final String CHECKED_AT = "2026-12-21T01:00:00.000000Z";

  private final JsonMapper jsonMapper = JsonMapper.builder().build();
  private final SafetyKoreaRecordNormalizer normalizer = new SafetyKoreaRecordNormalizer();

  @Mock private CategoryPolicyService categoryPolicyService;
  @Mock private CategoryPolicyValidator categoryPolicyValidator;
  @Mock private SafetyKoreaClient safetyKoreaClient;

  private ProductCheckService service;

  @BeforeEach
  void setUp() {
    service =
        new ProductCheckService(
            categoryPolicyService,
            categoryPolicyValidator,
            safetyKoreaClient,
            normalizer,
            FIXED_CLOCK);
  }

  @Test
  void allowsRegistrationWhenCertificationMatchesAndBothRecallsAreEmpty() {
    ValidatedCategoryPolicy policy =
        policyWithCert(
            new CategoryCertificationType(
                11L, CertificationType.SAFETY_CONFIRMATION, true, true, false, false, true, "안내"));
    when(categoryPolicyService.loadValidatedPolicy(11L)).thenReturn(policy);
    doNothing().when(categoryPolicyValidator).assertRegistrationReady(policy);

    JsonNode certData =
        json(
            """
            {
              "certUid": 1001,
              "certNum": "CB067R3162-6001",
              "certDiv": "어린이제품 특별법 대상>안전확인 대상",
              "certState": "적합",
              "certOrganName": "한국건설생활환경시험연구원",
              "certDate": "20250115",
              "signDate": "20250116",
              "productName": "아기 블록 기본 세트",
              "brandName": "-",
              "modelName": "BB-001",
              "derivationModels": ["BB-001-PLUS"],
              "categoryName": "어린이>완구",
              "importDiv": "제조",
              "makerName": "(주)꼬물완구",
              "makerCntryName": "대한민국",
              "importerName": "",
              "certificationImageUrls": ["https://example.com/cert.jpg"]
            }
            """);

    when(safetyKoreaClient.fetchCertificationDetail("CB067R3162-6001"))
        .thenReturn(
            new SafetyKoreaApiResult(SafetyKoreaStatus.SUCCESS, "2000", certData, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchDomesticRecalls("certNum", "CB067R3162-6001"))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2000", null, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchDomesticRecalls("recallModelName", "bb-001"))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2000", null, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchForeignRecalls("recallModelName", "bb-001"))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2004", null, CHECKED_AT, 1));

    ProductCheckAssessmentResponse result =
        service.assess(
            new ProductCheckRequest(
                "11",
                "아기 블록 기본 세트",
                "bb-001",
                null,
                "꼬물완구",
                "SAFETY_CONFIRMATION",
                "CB067R3162-6001"));

    assertThat(result.registrationAllowed()).isTrue();
    assertThat(result.blockingCodes()).isEmpty();
    assertThat(result.checks()).hasSize(2);

    ProductCertificationCheckResponse certCheck =
        (ProductCertificationCheckResponse) result.checks().get(0);
    assertThat(certCheck.resultStatus()).isEqualTo("SUCCESS");
    assertThat(certCheck.matchStatus()).isEqualTo("MATCH");
    assertThat(certCheck.restrictionFound()).isFalse();
    assertThat(certCheck.source().apiId()).isEqualTo("SAFETY-01");
    assertThat(certCheck.officialRecords()).hasSize(1);
    assertThat(certCheck.officialRecords().getFirst().certifiedOn()).isEqualTo("2025-01-15");
    assertThat(certCheck.officialRecords().getFirst().brandName()).isNull();
    // Minor difference on manufacturer should be recorded without blocking
    assertThat(certCheck.differences())
        .anySatisfy(diff -> {
          assertThat(diff.field()).isEqualTo("manufacturer");
          assertThat(diff.severity()).isEqualTo("MINOR");
          assertThat(diff.blocking()).isFalse();
        });

    ProductRecallCheckResponse recallCheck = (ProductRecallCheckResponse) result.checks().get(1);
    assertThat(recallCheck.resultStatus()).isEqualTo("EMPTY");
    assertThat(recallCheck.matchStatus()).isEqualTo("NOT_APPLICABLE");
    assertThat(recallCheck.restrictionFound()).isFalse();
    assertThat(recallCheck.domestic().resultStatus()).isEqualTo("EMPTY");
    assertThat(recallCheck.domestic().restrictionFound()).isFalse();
    assertThat(recallCheck.foreign().resultStatus()).isEqualTo("EMPTY");
    assertThat(recallCheck.foreign().restrictionFound()).isFalse();
  }

  @Test
  void matchesDerivativeModelAgainstOfficialDerivationModelsAndAllowsNonCbPrefix() {
    ValidatedCategoryPolicy policy =
        policyWithCert(
            new CategoryCertificationType(
                15L, CertificationType.SAFETY_CONFIRMATION, true, true, false, false, true, "안내"));
    when(categoryPolicyService.loadValidatedPolicy(15L)).thenReturn(policy);
    doNothing().when(categoryPolicyValidator).assertRegistrationReady(policy);

    JsonNode certData =
        json(
            """
            {
              "certUid": 2002,
              "certNum": "B403W042-7001",
              "certDiv": "어린이제품 특별법 대상>안전확인 대상",
              "certState": "적합",
              "productName": "어린이 자전거",
              "modelName": "BIKE-100",
              "derivationModels": ["BIKE-100-BLUE", "BIKE-100-PINK"],
              "categoryName": "완구",
              "makerName": "꼬물자전거"
            }
            """);

    when(safetyKoreaClient.fetchCertificationDetail("B403W042-7001"))
        .thenReturn(
            new SafetyKoreaApiResult(SafetyKoreaStatus.SUCCESS, "2000", certData, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchDomesticRecalls(any(), any()))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2000", null, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchForeignRecalls(any(), any()))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2004", null, CHECKED_AT, 1));

    ProductCheckAssessmentResponse result =
        service.assess(
            new ProductCheckRequest(
                "15",
                "어린이 자전거",
                "BIKE-999",
                "bike-100-blue",
                "꼬물자전거",
                "SAFETY_CONFIRMATION",
                "B403W042-7001"));

    assertThat(result.registrationAllowed()).isTrue();
    ProductCertificationCheckResponse certCheck =
        (ProductCertificationCheckResponse) result.checks().get(0);
    assertThat(certCheck.matchStatus()).isEqualTo("MATCH");
  }

  @Test
  void blocksWhenCertificationErrorsEvenIfBothRecallsAreEmpty() {
    ValidatedCategoryPolicy policy =
        policyWithCert(
            new CategoryCertificationType(
                11L, CertificationType.SAFETY_CONFIRMATION, true, true, false, false, true, "안내"));
    when(categoryPolicyService.loadValidatedPolicy(11L)).thenReturn(policy);
    doNothing().when(categoryPolicyValidator).assertRegistrationReady(policy);

    when(safetyKoreaClient.fetchCertificationDetail("CB067R3162-6001"))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.ERROR, "5000", null, CHECKED_AT, 3));
    when(safetyKoreaClient.fetchDomesticRecalls(any(), any()))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2000", null, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchForeignRecalls(any(), any()))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2004", null, CHECKED_AT, 1));

    ProductCheckAssessmentResponse result =
        service.assess(
            new ProductCheckRequest(
                "11", "아기 블록", "BB-001", null, "꼬물완구", "SAFETY_CONFIRMATION", "CB067R3162-6001"));

    assertThat(result.registrationAllowed()).isFalse();
    assertThat(result.blockingCodes()).contains("CERTIFICATION_LOOKUP_ERROR");

    ProductCertificationCheckResponse certCheck =
        (ProductCertificationCheckResponse) result.checks().get(0);
    assertThat(certCheck.resultStatus()).isEqualTo("ERROR");
    assertThat(certCheck.restrictionFound()).isNull();

    ProductRecallCheckResponse recallCheck = (ProductRecallCheckResponse) result.checks().get(1);
    assertThat(recallCheck.resultStatus()).isEqualTo("EMPTY");
    assertThat(recallCheck.restrictionFound()).isFalse();
  }

  @Test
  void blocksWhenOneRecallScopeFailsWithoutTurningItIntoEmpty() {
    ValidatedCategoryPolicy policy =
        policyWithCert(
            new CategoryCertificationType(
                11L, CertificationType.SAFETY_CONFIRMATION, true, true, false, false, true, "안내"));
    when(categoryPolicyService.loadValidatedPolicy(11L)).thenReturn(policy);
    doNothing().when(categoryPolicyValidator).assertRegistrationReady(policy);

    JsonNode certData =
        json(
            """
            {
              "certUid": 1001,
              "certNum": "CB067R3162-6001",
              "certDiv": "어린이제품 특별법 대상>안전확인 대상",
              "certState": "적합",
              "modelName": "BB-001",
              "categoryName": "완구"
            }
            """);
    when(safetyKoreaClient.fetchCertificationDetail("CB067R3162-6001"))
        .thenReturn(
            new SafetyKoreaApiResult(SafetyKoreaStatus.SUCCESS, "2000", certData, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchDomesticRecalls(any(), any()))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2000", null, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchForeignRecalls("recallModelName", "BB-001"))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.ERROR, null, null, CHECKED_AT, 3));

    ProductCheckAssessmentResponse result =
        service.assess(
            new ProductCheckRequest(
                "11", "아기 블록", "BB-001", null, "꼬물완구", "SAFETY_CONFIRMATION", "CB067R3162-6001"));

    assertThat(result.registrationAllowed()).isFalse();
    assertThat(result.blockingCodes()).contains("RECALL_LOOKUP_ERROR");

    ProductRecallCheckResponse recallCheck = (ProductRecallCheckResponse) result.checks().get(1);
    assertThat(recallCheck.resultStatus()).isEqualTo("ERROR");
    assertThat(recallCheck.restrictionFound()).isNull();
    assertThat(recallCheck.domestic().resultStatus()).isEqualTo("EMPTY");
    assertThat(recallCheck.foreign().resultStatus()).isEqualTo("ERROR");
    assertThat(recallCheck.foreign().restrictionFound()).isNull();
  }

  @Test
  void blocksOnInvalidCertStateModelMismatchAndDivisionMismatch() {
    ValidatedCategoryPolicy policy =
        policyWithCert(
            new CategoryCertificationType(
                11L, CertificationType.SAFETY_CERTIFICATION, true, true, false, false, true, "안내"));
    when(categoryPolicyService.loadValidatedPolicy(11L)).thenReturn(policy);
    doNothing().when(categoryPolicyValidator).assertRegistrationReady(policy);

    JsonNode certData =
        json(
            """
            {
              "certUid": 3001,
              "certNum": "CB067R3162-6001",
              "certDiv": "어린이제품 특별법 대상>안전확인 대상",
              "certState": "기간만료",
              "modelName": "OTHER-MODEL",
              "derivationModels": [],
              "categoryName": "완구"
            }
            """);
    when(safetyKoreaClient.fetchCertificationDetail("CB067R3162-6001"))
        .thenReturn(
            new SafetyKoreaApiResult(SafetyKoreaStatus.SUCCESS, "2000", certData, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchDomesticRecalls(any(), any()))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2000", null, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchForeignRecalls(any(), any()))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2004", null, CHECKED_AT, 1));

    ProductCheckAssessmentResponse result =
        service.assess(
            new ProductCheckRequest(
                "11", "아기 블록", "BB-001", null, "꼬물완구", "SAFETY_CERTIFICATION", "CB067R3162-6001"));

    assertThat(result.registrationAllowed()).isFalse();
    assertThat(result.blockingCodes())
        .contains(
            "CERTIFICATION_STATE_INVALID",
            "CERTIFICATION_DIVISION_MISMATCH",
            "CERTIFICATION_MODEL_MISMATCH");

    ProductCertificationCheckResponse certCheck =
        (ProductCertificationCheckResponse) result.checks().get(0);
    assertThat(certCheck.restrictionFound()).isTrue();
    assertThat(certCheck.matchStatus()).isEqualTo("MISMATCH");
    assertThat(certCheck.officialRecords().getFirst().certificationStatus()).isEqualTo("INVALID");
  }

  @Test
  void blocksOnDomesticRecallMatchAndDeduplicatesByRecallUid() {
    ValidatedCategoryPolicy policy =
        policyWithCert(
            new CategoryCertificationType(
                11L, CertificationType.SAFETY_CONFIRMATION, true, true, false, false, true, "안내"));
    when(categoryPolicyService.loadValidatedPolicy(11L)).thenReturn(policy);
    doNothing().when(categoryPolicyValidator).assertRegistrationReady(policy);

    JsonNode certData =
        json(
            """
            {
              "certUid": 1001,
              "certNum": "CB067R3162-6001",
              "certDiv": "어린이제품 특별법 대상>안전확인 대상",
              "certState": "적합",
              "modelName": "DYS-061",
              "categoryName": "완구"
            }
            """);
    JsonNode recallList =
        json(
            """
            [
              {
                "recallUid": "10023330",
                "recallProductName": "완구 세트",
                "recallModelName": "(모델명) DYS-061",
                "certNum": "CB067R3162-6001",
                "recallCmpnyDivName": "수입업자",
                "recallTypeName": "명령에따른리콜",
                "publishDate": "20260110",
                "harmDscr": "프탈레이트 검출\\r\\n주의"
              }
            ]
            """);

    when(safetyKoreaClient.fetchCertificationDetail("CB067R3162-6001"))
        .thenReturn(
            new SafetyKoreaApiResult(SafetyKoreaStatus.SUCCESS, "2000", certData, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchDomesticRecalls("certNum", "CB067R3162-6001"))
        .thenReturn(
            new SafetyKoreaApiResult(SafetyKoreaStatus.SUCCESS, "2000", recallList, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchDomesticRecalls("recallModelName", "DYS-061"))
        .thenReturn(
            new SafetyKoreaApiResult(SafetyKoreaStatus.SUCCESS, "2000", recallList, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchForeignRecalls("recallModelName", "DYS-061"))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2004", null, CHECKED_AT, 1));

    ProductCheckAssessmentResponse result =
        service.assess(
            new ProductCheckRequest(
                "11", "완구 세트", "DYS-061", null, "꼬물완구", "SAFETY_CONFIRMATION", "CB067R3162-6001"));

    assertThat(result.registrationAllowed()).isFalse();
    assertThat(result.blockingCodes()).containsExactly("RECALL_RESTRICTED");

    ProductRecallCheckResponse recallCheck = (ProductRecallCheckResponse) result.checks().get(1);
    assertThat(recallCheck.resultStatus()).isEqualTo("SUCCESS");
    assertThat(recallCheck.matchStatus()).isEqualTo("MATCH");
    assertThat(recallCheck.restrictionFound()).isTrue();
    assertThat(recallCheck.domestic().officialRecords()).hasSize(1);
    assertThat(recallCheck.domestic().officialRecords().getFirst().companyDivision())
        .isEqualTo("수입업자");
    assertThat(recallCheck.domestic().officialRecords().getFirst().hazardSummary())
        .isEqualTo("프탈레이트 검출\n주의");
  }

  @Test
  void allowsWhenRecallCandidateIsClearlyDifferentProductAndReEvaluatesOnInputChange() {
    ValidatedCategoryPolicy policy =
        policyWithCert(
            new CategoryCertificationType(
                11L, CertificationType.SAFETY_CONFIRMATION, true, true, false, false, true, "안내"));
    when(categoryPolicyService.loadValidatedPolicy(11L)).thenReturn(policy);
    doNothing().when(categoryPolicyValidator).assertRegistrationReady(policy);

    JsonNode certData =
        json(
            """
            {
              "certUid": 1001,
              "certNum": "CB067R3162-6001",
              "certDiv": "어린이제품 특별법 대상>안전확인 대상",
              "certState": "적합",
              "modelName": "SAFE-100",
              "categoryName": "완구"
            }
            """);
    JsonNode unrelatedForeign =
        json(
            """
            [
              {
                "fRecallUid": "42",
                "recallProductName": "Other Toy",
                "recallModelName": "SAFE-100-OLD-V2",
                "makerName": "회사정보없음",
                "recallUrl": "https://example.com/recall/42\\n",
                "imageUrl": "https://example.com/1.jpg, https://example.com/2.jpg"
              }
            ]
            """);

    when(safetyKoreaClient.fetchCertificationDetail("CB067R3162-6001"))
        .thenReturn(
            new SafetyKoreaApiResult(SafetyKoreaStatus.SUCCESS, "2000", certData, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchDomesticRecalls(any(), any()))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2000", null, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchForeignRecalls("recallModelName", "SAFE-100"))
        .thenReturn(
            new SafetyKoreaApiResult(
                SafetyKoreaStatus.SUCCESS, "2000", unrelatedForeign, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchForeignRecalls("recallModelName", "SAFE-100-OLD-V2"))
        .thenReturn(
            new SafetyKoreaApiResult(
                SafetyKoreaStatus.SUCCESS, "2000", unrelatedForeign, CHECKED_AT, 1));

    ProductCheckAssessmentResponse first =
        service.assess(
            new ProductCheckRequest(
                "11", "안전 완구", "SAFE-100", null, "꼬물완구", "SAFETY_CONFIRMATION", "CB067R3162-6001"));

    assertThat(first.registrationAllowed()).isTrue();
    ProductRecallCheckResponse firstRecall = (ProductRecallCheckResponse) first.checks().get(1);
    assertThat(firstRecall.restrictionFound()).isFalse();
    assertThat(firstRecall.foreign().matchStatus()).isEqualTo("MISMATCH");
    assertThat(firstRecall.foreign().officialRecords().getFirst().manufacturer()).isNull();
    assertThat(firstRecall.foreign().officialRecords().getFirst().referenceUrl())
        .isEqualTo("https://example.com/recall/42");
    assertThat(firstRecall.foreign().officialRecords().getFirst().imageUrls()).hasSize(2);

    // Input change: switch model_name to the recalled model -> immediately blocked
    ProductCheckAssessmentResponse second =
        service.assess(
            new ProductCheckRequest(
                "11",
                "안전 완구",
                "SAFE-100-OLD-V2",
                null,
                "꼬물완구",
                "SAFETY_CONFIRMATION",
                "CB067R3162-6001"));

    assertThat(second.registrationAllowed()).isFalse();
    assertThat(second.blockingCodes())
        .contains("CERTIFICATION_MODEL_MISMATCH", "RECALL_RESTRICTED");
    verify(safetyKoreaClient).fetchForeignRecalls(eq("recallModelName"), eq("SAFE-100-OLD-V2"));
  }

  @Test
  void handlesUnsupportedCertificationWithoutCallingSafety01() {
    ValidatedCategoryPolicy policy =
        policyWithCert(
            new CategoryCertificationType(
                11L,
                CertificationType.SUPPLIER_CONFORMITY,
                false,
                false,
                false,
                false,
                false,
                "안내"));
    when(categoryPolicyService.loadValidatedPolicy(11L)).thenReturn(policy);
    doNothing().when(categoryPolicyValidator).assertRegistrationReady(policy);
    when(safetyKoreaClient.fetchDomesticRecalls("recallModelName", "SUP-01"))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2000", null, CHECKED_AT, 1));
    when(safetyKoreaClient.fetchForeignRecalls("recallModelName", "SUP-01"))
        .thenReturn(new SafetyKoreaApiResult(SafetyKoreaStatus.EMPTY, "2004", null, CHECKED_AT, 1));

    ProductCheckAssessmentResponse result =
        service.assess(
            new ProductCheckRequest(
                "11", "공급자적합 상품", "SUP-01", null, "꼬물완구", "SUPPLIER_CONFORMITY", null));

    assertThat(result.registrationAllowed()).isFalse();
    assertThat(result.blockingCodes()).containsExactly("CERTIFICATION_UNSUPPORTED");
    ProductCertificationCheckResponse certCheck =
        (ProductCertificationCheckResponse) result.checks().get(0);
    assertThat(certCheck.resultStatus()).isEqualTo("UNSUPPORTED");
    assertThat(certCheck.restrictionFound()).isNull();
    verify(safetyKoreaClient, never()).fetchCertificationDetail(any());
  }

  @Test
  void rejectsInvalidInputAndDisallowedCategoryPolicy() {
    assertThatThrownBy(() ->
            service.assess(
                new ProductCheckRequest(
                    "abc", "상품", "M1", null, "제조사", "SAFETY_CONFIRMATION", "CB01")))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    ValidatedCategoryPolicy unready =
        policyWithCert(
            new CategoryCertificationType(
                11L, CertificationType.SAFETY_CONFIRMATION, true, true, false, false, true, "안내"));
    when(categoryPolicyService.loadValidatedPolicy(11L)).thenReturn(unready);
    doThrow(new ApiException(MetaErrorCode.CATEGORY_POLICY_INVALID, "미완성"))
        .when(categoryPolicyValidator)
        .assertRegistrationReady(unready);

    assertThatThrownBy(() ->
            service.assess(
                new ProductCheckRequest(
                    "11", "상품", "M1", null, "제조사", "SAFETY_CONFIRMATION", "CB01")))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(MetaErrorCode.CATEGORY_POLICY_INVALID);
  }

  private ValidatedCategoryPolicy policyWithCert(CategoryCertificationType certType) {
    Category category = new Category(certType.categoryId(), 1L, "TOY", "완구", 1);
    ParsedFieldDefinition modelField =
        new ParsedFieldDefinition(
            "model_name",
            "모델명",
            FieldValueType.TEXT,
            certType.matchRequired(),
            "model_name",
            Map.of("max_length", 200),
            200,
            null,
            null,
            List.of(),
            null,
            1);
    return new ValidatedCategoryPolicy(
        category,
        List.of(modelField),
        "CHILDREN_PRODUCTS",
        List.of(),
        List.of(certType),
        true,
        List.of());
  }

  private JsonNode json(String raw) {
    return jsonMapper.readTree(raw);
  }
}
