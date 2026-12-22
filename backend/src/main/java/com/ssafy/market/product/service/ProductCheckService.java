package com.ssafy.market.product.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.meta.domain.CategoryCertificationType;
import com.ssafy.market.meta.domain.CertificationType;
import com.ssafy.market.meta.domain.ParsedFieldDefinition;
import com.ssafy.market.meta.domain.ValidatedCategoryPolicy;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.service.CategoryPolicyService;
import com.ssafy.market.meta.service.CategoryPolicyValidator;
import com.ssafy.market.product.dto.request.ProductCheckRequest;
import com.ssafy.market.product.dto.response.CertificationOfficialRecordResponse;
import com.ssafy.market.product.dto.response.CheckDifferenceResponse;
import com.ssafy.market.product.dto.response.DomesticRecallOfficialRecordResponse;
import com.ssafy.market.product.dto.response.ForeignRecallOfficialRecordResponse;
import com.ssafy.market.product.dto.response.ProductCertificationCheckResponse;
import com.ssafy.market.product.dto.response.ProductCheckAssessmentResponse;
import com.ssafy.market.product.dto.response.ProductCheckInputsResponse;
import com.ssafy.market.product.dto.response.ProductCheckSourceResponse;
import com.ssafy.market.product.dto.response.ProductRecallCheckResponse;
import com.ssafy.market.product.dto.response.ProductRecallScopeCheckResponse;
import com.ssafy.market.product.external.HttpSafetyKoreaClient;
import com.ssafy.market.product.external.SafetyKoreaApiResult;
import com.ssafy.market.product.external.SafetyKoreaClient;
import com.ssafy.market.product.external.SafetyKoreaQueryCondition;
import com.ssafy.market.product.external.SafetyKoreaStatus;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
public class ProductCheckService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");

  private static final String PROVIDER_SAFETY_KOREA = "SAFETY_KOREA";
  private static final String API_PREFIX = "/openapi/api";
  private static final String DISPLAY_SAFETY_01 = "국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세";
  private static final String DISPLAY_SAFETY_02 = "국가기술표준원 제품안전정보센터(SafetyKorea) 국내 리콜";
  private static final String DISPLAY_SAFETY_03 = "국가기술표준원 제품안전정보센터(SafetyKorea) 국외 리콜";

  private static final String CHECK_KIND_CERTIFICATION = "CERTIFICATION";
  private static final String CHECK_KIND_RECALL = "RECALL";

  private static final String STATUS_SUCCESS = "SUCCESS";
  private static final String STATUS_EMPTY = "EMPTY";
  private static final String STATUS_UNSUPPORTED = "UNSUPPORTED";
  private static final String STATUS_ERROR = "ERROR";

  private static final String MATCH_MATCH = "MATCH";
  private static final String MATCH_MISMATCH = "MISMATCH";
  private static final String MATCH_INDETERMINATE = "INDETERMINATE";
  private static final String MATCH_NOT_APPLICABLE = "NOT_APPLICABLE";

  private static final String SEVERITY_BLOCKING = "BLOCKING";
  private static final String SEVERITY_MINOR = "MINOR";

  private final CategoryPolicyService categoryPolicyService;
  private final CategoryPolicyValidator categoryPolicyValidator;
  private final SafetyKoreaClient safetyKoreaClient;
  private final SafetyKoreaRecordNormalizer normalizer;
  private final Clock clock;

  /** PRODUCT-02: 현재 입력으로 품목 정책과 공식 인증·국내외 리콜을 사전 검사한다. 영구 저장하지 않는다. */
  public ProductCheckAssessmentResponse assess(ProductCheckRequest request) {
    if (request == null) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "입력값을 확인해 주세요.");
    }

    Long categoryId = parsePositiveCategoryId(request.categoryId());
    ValidatedCategoryPolicy policy = categoryPolicyService.loadValidatedPolicy(categoryId);
    categoryPolicyValidator.assertRegistrationReady(policy);

    CertificationType certificationType = parseCertificationType(request.certificationType());
    CategoryCertificationType certPolicy =
        policy
            .findCertificationType(certificationType)
            .orElseThrow(() ->
                new ApiException(
                    MetaErrorCode.CATEGORY_POLICY_INVALID, "해당 품목에서 허용되지 않은 인증 유형입니다."));

    NormalizedInput input = validateAndNormalizeInput(request, policy, certPolicy, categoryId);
    return evaluateNormalized(policy, certPolicy, input);
  }

  /** PRODUCT-03: 이미 검증된 품목 정책과 정규화 입력으로 공식 인증·국내외 리콜 최종 재검사를 수행한다. */
  public ProductCheckAssessmentResponse assessValidated(
      ValidatedCategoryPolicy policy,
      CategoryCertificationType certPolicy,
      String name,
      String modelName,
      String derivativeModel,
      String manufacturer,
      String certificationNumber) {
    NormalizedInput input =
        new NormalizedInput(
            policy.category().id(),
            name,
            modelName,
            derivativeModel,
            manufacturer,
            certPolicy.certificationType(),
            certificationNumber);
    return evaluateNormalized(policy, certPolicy, input);
  }

  private ProductCheckAssessmentResponse evaluateNormalized(
      ValidatedCategoryPolicy policy, CategoryCertificationType certPolicy, NormalizedInput input) {
    LinkedHashSet<String> blockingCodes = new LinkedHashSet<>();
    LinkedHashSet<String> guidance = new LinkedHashSet<>();

    ProductCertificationCheckResponse certificationCheck =
        evaluateCertification(input, policy, certPolicy, blockingCodes, guidance);

    ProductRecallCheckResponse recallCheck = evaluateRecalls(input, blockingCodes, guidance);

    boolean registrationAllowed = blockingCodes.isEmpty();
    if (registrationAllowed) {
      guidance.add("등록 가능한 검사 결과입니다. 조회 시점 이후의 변경 가능성을 확인해 주세요.");
      if (hasMinorDifferences(certificationCheck)) {
        guidance.add("제조사 또는 품목 분류에 경미한 차이가 있습니다. 표시된 공식 기록을 확인해 주세요.");
      }
    }

    ProductCheckInputsResponse inputsResponse =
        new ProductCheckInputsResponse(
            String.valueOf(input.categoryId()),
            input.name(),
            input.modelName(),
            input.derivativeModel(),
            input.manufacturer(),
            input.certificationType().name(),
            input.certificationNumber());

    return new ProductCheckAssessmentResponse(
        inputsResponse,
        List.of(certificationCheck, recallCheck),
        registrationAllowed,
        List.copyOf(blockingCodes),
        List.copyOf(guidance));
  }

  private ProductCertificationCheckResponse evaluateCertification(
      NormalizedInput input,
      ValidatedCategoryPolicy policy,
      CategoryCertificationType certPolicy,
      Set<String> blockingCodes,
      Set<String> guidance) {
    if (!certPolicy.lookupSupported()) {
      String checkedAt = ServerTime.now(clock);
      if (!certPolicy.allowUnsupported()) {
        blockingCodes.add("CERTIFICATION_UNSUPPORTED");
        guidance.add("선택한 인증 유형은 공식 조회가 지원되지 않아 등록할 수 없습니다.");
      }
      return new ProductCertificationCheckResponse(
          CHECK_KIND_CERTIFICATION,
          STATUS_UNSUPPORTED,
          MATCH_NOT_APPLICABLE,
          checkedAt,
          null,
          null,
          List.of(),
          List.of());
    }

    List<SafetyKoreaQueryCondition> conditions =
        List.of(new SafetyKoreaQueryCondition("certNum", input.certificationNumber()));
    SafetyKoreaApiResult apiResult =
        safetyKoreaClient.fetchCertificationDetail(input.certificationNumber());
    ProductCheckSourceResponse source =
        new ProductCheckSourceResponse(
            PROVIDER_SAFETY_KOREA,
            "SAFETY-01",
            API_PREFIX + HttpSafetyKoreaClient.ENDPOINT_CERTIFICATION_DETAIL,
            DISPLAY_SAFETY_01,
            conditions,
            apiResult.externalResultCode());

    if (apiResult.status() == SafetyKoreaStatus.ERROR) {
      blockingCodes.add("CERTIFICATION_LOOKUP_ERROR");
      guidance.add("공식 인증 조회 중 외부 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");
      return new ProductCertificationCheckResponse(
          CHECK_KIND_CERTIFICATION,
          STATUS_ERROR,
          MATCH_INDETERMINATE,
          apiResult.checkedAt(),
          null,
          source,
          List.of(),
          List.of());
    }

    if (apiResult.status() == SafetyKoreaStatus.EMPTY) {
      if (!certPolicy.allowCertEmpty()) {
        blockingCodes.add("CERTIFICATION_NOT_FOUND");
        guidance.add("입력한 인증번호의 공식 인증 기록을 찾을 수 없습니다. 인증번호를 확인해 주세요.");
      }
      return new ProductCertificationCheckResponse(
          CHECK_KIND_CERTIFICATION,
          STATUS_EMPTY,
          MATCH_NOT_APPLICABLE,
          apiResult.checkedAt(),
          false,
          source,
          List.of(),
          List.of());
    }

    CertificationOfficialRecordResponse official =
        normalizer.normalizeCertification(apiResult.resultData());
    if (official == null) {
      blockingCodes.add("CERTIFICATION_LOOKUP_ERROR");
      guidance.add("공식 인증 응답을 해석할 수 없습니다. 잠시 후 다시 시도해 주세요.");
      return new ProductCertificationCheckResponse(
          CHECK_KIND_CERTIFICATION,
          STATUS_ERROR,
          MATCH_INDETERMINATE,
          apiResult.checkedAt(),
          null,
          source,
          List.of(),
          List.of());
    }

    List<CheckDifferenceResponse> differences = new ArrayList<>();
    boolean restrictionFound = false;

    if (!"VALID".equals(official.certificationStatus())) {
      restrictionFound = true;
      blockingCodes.add("CERTIFICATION_STATE_INVALID");
      guidance.add("공식 인증 상태가 적합이 아닙니다. 유효한 인증번호인지 확인해 주세요.");
      String stateMessage =
          official.certificationStatusRaw() == null
              ? "공식 인증 상태를 확인할 수 없습니다."
              : "공식 인증 상태가 '" + official.certificationStatusRaw() + "'(비적합)으로 확인되었습니다.";
      differences.add(
          new CheckDifferenceResponse(
              "certification_status",
              SEVERITY_BLOCKING,
              true,
              "VALID",
              official.certificationStatusRaw(),
              "CERT_STATE_INVALID",
              stateMessage));
    }

    if (!isCertificationDivisionCompatible(
        input.certificationType(), official.certificationDivision())) {
      blockingCodes.add("CERTIFICATION_DIVISION_MISMATCH");
      guidance.add("선택한 인증 유형과 공식 인증 구분이 일치하지 않습니다.");
      differences.add(
          new CheckDifferenceResponse(
              "certification_division",
              SEVERITY_BLOCKING,
              true,
              input.certificationType().name(),
              official.certificationDivision(),
              "CERT_DIV_MISMATCH",
              "선택한 인증 유형과 공식 인증 구분이 일치하지 않습니다."));
    }

    String matchStatus = evaluateCertificationModelMatch(input, official, certPolicy, differences);
    if (MATCH_MISMATCH.equals(matchStatus)) {
      blockingCodes.add("CERTIFICATION_MODEL_MISMATCH");
      guidance.add("입력한 모델명 또는 파생모델명이 공식 인증 기록과 일치하지 않습니다.");
    } else if (MATCH_INDETERMINATE.equals(matchStatus) && certPolicy.matchRequired()) {
      blockingCodes.add("CERTIFICATION_MODEL_INDETERMINATE");
      guidance.add("공식 인증 기록에서 모델명을 대조할 수 없어 등록이 제한됩니다.");
    }

    evaluateMinorCertificationDifferences(input, policy, official, differences);

    return new ProductCertificationCheckResponse(
        CHECK_KIND_CERTIFICATION,
        STATUS_SUCCESS,
        matchStatus,
        apiResult.checkedAt(),
        restrictionFound,
        source,
        List.of(official),
        List.copyOf(differences));
  }

  private ProductRecallCheckResponse evaluateRecalls(
      NormalizedInput input, Set<String> blockingCodes, Set<String> guidance) {
    ProductRecallScopeCheckResponse<DomesticRecallOfficialRecordResponse> domestic =
        evaluateDomesticRecalls(input);
    ProductRecallScopeCheckResponse<ForeignRecallOfficialRecordResponse> foreign =
        evaluateForeignRecalls(input);
    String overallCheckedAt = ServerTime.now(clock);

    String overallResultStatus;
    String overallMatchStatus;
    Boolean overallRestrictionFound;

    if (STATUS_ERROR.equals(domestic.resultStatus())
        || STATUS_ERROR.equals(foreign.resultStatus())) {
      overallResultStatus = STATUS_ERROR;
      overallMatchStatus = MATCH_INDETERMINATE;
      overallRestrictionFound = null;
      blockingCodes.add("RECALL_LOOKUP_ERROR");
      guidance.add("국내 또는 국외 리콜 조회 중 외부 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");
    } else if (STATUS_UNSUPPORTED.equals(domestic.resultStatus())
        || STATUS_UNSUPPORTED.equals(foreign.resultStatus())) {
      overallResultStatus = STATUS_UNSUPPORTED;
      overallMatchStatus = MATCH_NOT_APPLICABLE;
      overallRestrictionFound = null;
      blockingCodes.add("RECALL_UNSUPPORTED");
      guidance.add("리콜 조회 조건이 충분하지 않거나 지원되지 않아 등록할 수 없습니다.");
    } else if (STATUS_EMPTY.equals(domestic.resultStatus())
        && STATUS_EMPTY.equals(foreign.resultStatus())) {
      overallResultStatus = STATUS_EMPTY;
      overallMatchStatus = MATCH_NOT_APPLICABLE;
      overallRestrictionFound = false;
    } else {
      overallResultStatus = STATUS_SUCCESS;
      if (Boolean.TRUE.equals(domestic.restrictionFound())
          || Boolean.TRUE.equals(foreign.restrictionFound())) {
        overallMatchStatus = MATCH_MATCH;
        overallRestrictionFound = true;
        blockingCodes.add("RECALL_RESTRICTED");
        guidance.add("리콜 제한 대상 상품으로 확인되어 등록할 수 없습니다.");
      } else if (domestic.restrictionFound() == null || foreign.restrictionFound() == null) {
        overallMatchStatus = MATCH_INDETERMINATE;
        overallRestrictionFound = null;
        blockingCodes.add("RECALL_INDETERMINATE");
        guidance.add("리콜 후보 기록의 동일 상품 여부를 확정할 수 없어 등록이 제한됩니다.");
      } else {
        overallMatchStatus = MATCH_MISMATCH;
        overallRestrictionFound = false;
      }
    }

    return new ProductRecallCheckResponse(
        CHECK_KIND_RECALL,
        overallResultStatus,
        overallMatchStatus,
        overallCheckedAt,
        overallRestrictionFound,
        domestic,
        foreign);
  }

  private ProductRecallScopeCheckResponse<DomesticRecallOfficialRecordResponse>
      evaluateDomesticRecalls(NormalizedInput input) {
    List<SafetyKoreaQueryCondition> conditions = buildDomesticRecallConditions(input);
    if (conditions.isEmpty()) {
      return new ProductRecallScopeCheckResponse<>(
          STATUS_UNSUPPORTED,
          MATCH_NOT_APPLICABLE,
          null,
          ServerTime.now(clock),
          null,
          List.of(),
          List.of());
    }

    Map<String, DomesticRecallOfficialRecordResponse> deduped = new LinkedHashMap<>();
    List<SafetyKoreaQueryCondition> executed = new ArrayList<>();
    String lastExternalCode = null;
    String lastCheckedAt = ServerTime.now(clock);
    boolean anyError = false;

    for (SafetyKoreaQueryCondition condition : conditions) {
      executed.add(condition);
      SafetyKoreaApiResult result =
          safetyKoreaClient.fetchDomesticRecalls(condition.key(), condition.value());
      lastExternalCode = result.externalResultCode();
      lastCheckedAt = result.checkedAt();
      if (result.status() == SafetyKoreaStatus.ERROR) {
        anyError = true;
        break;
      }
      if (result.status() == SafetyKoreaStatus.SUCCESS) {
        for (DomesticRecallOfficialRecordResponse record :
            normalizer.normalizeDomesticRecalls(result.resultData())) {
          String key =
              record.recordId() != null
                  ? record.recordId()
                  : "anon-" + deduped.size() + "-" + record.productName();
          deduped.putIfAbsent(key, record);
        }
      }
    }

    ProductCheckSourceResponse source =
        new ProductCheckSourceResponse(
            PROVIDER_SAFETY_KOREA,
            "SAFETY-02",
            API_PREFIX + HttpSafetyKoreaClient.ENDPOINT_DOMESTIC_RECALL,
            DISPLAY_SAFETY_02,
            List.copyOf(executed),
            lastExternalCode);

    if (anyError) {
      return new ProductRecallScopeCheckResponse<>(
          STATUS_ERROR, MATCH_INDETERMINATE, null, lastCheckedAt, source, List.of(), List.of());
    }

    if (deduped.isEmpty()) {
      return new ProductRecallScopeCheckResponse<>(
          STATUS_EMPTY, MATCH_NOT_APPLICABLE, false, lastCheckedAt, source, List.of(), List.of());
    }

    List<DomesticRecallOfficialRecordResponse> records = List.copyOf(deduped.values());
    RecallMatchOutcome outcome = evaluateDomesticRecallMatches(input, records);
    return new ProductRecallScopeCheckResponse<>(
        STATUS_SUCCESS,
        outcome.matchStatus(),
        outcome.restrictionFound(),
        lastCheckedAt,
        source,
        records,
        outcome.differences());
  }

  private ProductRecallScopeCheckResponse<ForeignRecallOfficialRecordResponse>
      evaluateForeignRecalls(NormalizedInput input) {
    List<SafetyKoreaQueryCondition> conditions = buildForeignRecallConditions(input);
    if (conditions.isEmpty()) {
      return new ProductRecallScopeCheckResponse<>(
          STATUS_UNSUPPORTED,
          MATCH_NOT_APPLICABLE,
          null,
          ServerTime.now(clock),
          null,
          List.of(),
          List.of());
    }

    Map<String, ForeignRecallOfficialRecordResponse> deduped = new LinkedHashMap<>();
    List<SafetyKoreaQueryCondition> executed = new ArrayList<>();
    String lastExternalCode = null;
    String lastCheckedAt = ServerTime.now(clock);
    boolean anyError = false;

    for (SafetyKoreaQueryCondition condition : conditions) {
      executed.add(condition);
      SafetyKoreaApiResult result =
          safetyKoreaClient.fetchForeignRecalls(condition.key(), condition.value());
      lastExternalCode = result.externalResultCode();
      lastCheckedAt = result.checkedAt();
      if (result.status() == SafetyKoreaStatus.ERROR) {
        anyError = true;
        break;
      }
      if (result.status() == SafetyKoreaStatus.SUCCESS) {
        for (ForeignRecallOfficialRecordResponse record :
            normalizer.normalizeForeignRecalls(result.resultData())) {
          String key =
              record.recordId() != null
                  ? record.recordId()
                  : "anon-" + deduped.size() + "-" + record.productName();
          deduped.putIfAbsent(key, record);
        }
      }
    }

    ProductCheckSourceResponse source =
        new ProductCheckSourceResponse(
            PROVIDER_SAFETY_KOREA,
            "SAFETY-03",
            API_PREFIX + HttpSafetyKoreaClient.ENDPOINT_FOREIGN_RECALL,
            DISPLAY_SAFETY_03,
            List.copyOf(executed),
            lastExternalCode);

    if (anyError) {
      return new ProductRecallScopeCheckResponse<>(
          STATUS_ERROR, MATCH_INDETERMINATE, null, lastCheckedAt, source, List.of(), List.of());
    }

    if (deduped.isEmpty()) {
      return new ProductRecallScopeCheckResponse<>(
          STATUS_EMPTY, MATCH_NOT_APPLICABLE, false, lastCheckedAt, source, List.of(), List.of());
    }

    List<ForeignRecallOfficialRecordResponse> records = List.copyOf(deduped.values());
    RecallMatchOutcome outcome = evaluateForeignRecallMatches(input, records);
    return new ProductRecallScopeCheckResponse<>(
        STATUS_SUCCESS,
        outcome.matchStatus(),
        outcome.restrictionFound(),
        lastCheckedAt,
        source,
        records,
        outcome.differences());
  }

  private String evaluateCertificationModelMatch(
      NormalizedInput input,
      CertificationOfficialRecordResponse official,
      CategoryCertificationType certPolicy,
      List<CheckDifferenceResponse> differences) {
    Set<String> officialModels = new LinkedHashSet<>();
    String normalizedOfficialModel =
        SafetyKoreaRecordNormalizer.normalizeForComparison(official.modelName());
    if (normalizedOfficialModel != null) {
      officialModels.add(normalizedOfficialModel);
    }
    for (String derivation : official.derivationModels()) {
      String normalized = SafetyKoreaRecordNormalizer.normalizeForComparison(derivation);
      if (normalized != null) {
        officialModels.add(normalized);
      }
    }

    String sellerModel = SafetyKoreaRecordNormalizer.normalizeForComparison(input.modelName());
    String sellerDerivative =
        SafetyKoreaRecordNormalizer.normalizeForComparison(input.derivativeModel());

    if (officialModels.isEmpty() || (sellerModel == null && sellerDerivative == null)) {
      if (certPolicy.matchRequired()) {
        differences.add(
            new CheckDifferenceResponse(
                "model_name",
                SEVERITY_BLOCKING,
                true,
                input.modelName() != null ? input.modelName() : input.derivativeModel(),
                official.modelName(),
                "MODEL_INDETERMINATE",
                "공식 인증 기록의 모델명 정보가 부족하여 모델 일치 여부를 판정할 수 없습니다."));
      }
      return MATCH_INDETERMINATE;
    }

    boolean matched =
        (sellerModel != null && officialModels.contains(sellerModel))
            || (sellerDerivative != null && officialModels.contains(sellerDerivative));

    if (matched) {
      return MATCH_MATCH;
    }

    String field =
        (input.modelName() == null && input.derivativeModel() != null)
            ? "derivation_model"
            : "model_name";
    String sellerVal = input.modelName() != null ? input.modelName() : input.derivativeModel();
    differences.add(
        new CheckDifferenceResponse(
            field,
            SEVERITY_BLOCKING,
            true,
            sellerVal,
            official.modelName(),
            "MODEL_MISMATCH",
            "입력한 모델명과 공식 인증 기록의 모델명(파생모델 포함)이 일치하지 않습니다."));
    return MATCH_MISMATCH;
  }

  private void evaluateMinorCertificationDifferences(
      NormalizedInput input,
      ValidatedCategoryPolicy policy,
      CertificationOfficialRecordResponse official,
      List<CheckDifferenceResponse> differences) {
    String sellerMaker = SafetyKoreaRecordNormalizer.normalizeForComparison(input.manufacturer());
    String officialMaker =
        SafetyKoreaRecordNormalizer.normalizeForComparison(official.manufacturer());
    if (sellerMaker != null && officialMaker != null && !sellerMaker.equals(officialMaker)) {
      differences.add(
          new CheckDifferenceResponse(
              "manufacturer",
              SEVERITY_MINOR,
              false,
              input.manufacturer(),
              official.manufacturer(),
              "MANUFACTURER_DIFF",
              "입력한 제조사명과 공식 인증 기록의 제조사명이 다릅니다."));
    }

    String policyCategory =
        SafetyKoreaRecordNormalizer.normalizeForComparison(policy.category().name());
    String officialCategory =
        SafetyKoreaRecordNormalizer.normalizeForComparison(official.categoryName());
    if (policyCategory != null
        && officialCategory != null
        && !officialCategory.contains(policyCategory)
        && !policyCategory.contains(officialCategory)) {
      differences.add(
          new CheckDifferenceResponse(
              "category_name",
              SEVERITY_MINOR,
              false,
              policy.category().name(),
              official.categoryName(),
              "CATEGORY_DIFF",
              "선택한 품목명과 공식 인증 기록의 분류명이 다릅니다."));
    }
  }

  private RecallMatchOutcome evaluateDomesticRecallMatches(
      NormalizedInput input, List<DomesticRecallOfficialRecordResponse> records) {
    String sellerCert =
        SafetyKoreaRecordNormalizer.normalizeForComparison(input.certificationNumber());
    Set<String> sellerModels = collectNormalizedSellerModels(input);
    String sellerProduct = SafetyKoreaRecordNormalizer.normalizeForComparison(input.name());

    boolean anyMatched = false;
    boolean anyIndeterminate = false;
    List<CheckDifferenceResponse> differences = new ArrayList<>();

    for (DomesticRecallOfficialRecordResponse record : records) {
      boolean certMatch =
          sellerCert != null
              && record.certificationNumbers().stream()
                  .map(SafetyKoreaRecordNormalizer::normalizeForComparison)
                  .anyMatch(sellerCert::equals);
      boolean modelMatch =
          !sellerModels.isEmpty()
              && record.modelNames().stream()
                  .map(SafetyKoreaRecordNormalizer::normalizeForComparison)
                  .anyMatch(m -> m != null && sellerModels.contains(m));

      if (certMatch || modelMatch) {
        anyMatched = true;
        differences.add(
            new CheckDifferenceResponse(
                modelMatch ? "model_name" : "product_name",
                SEVERITY_BLOCKING,
                true,
                modelMatch
                    ? (input.modelName() != null ? input.modelName() : input.derivativeModel())
                    : input.name(),
                modelMatch ? record.modelNameRaw() : record.productName(),
                "RECALL_MATCHED",
                "국내 리콜 기록과 일치하는 제품으로 확인되었습니다."));
        continue;
      }

      boolean hasOfficialIdentifiers =
          !record.modelNames().isEmpty() || !record.certificationNumbers().isEmpty();
      if (!hasOfficialIdentifiers) {
        String officialProduct =
            SafetyKoreaRecordNormalizer.normalizeForComparison(record.productName());
        if (sellerProduct != null && sellerProduct.equals(officialProduct)) {
          anyMatched = true;
          differences.add(
              new CheckDifferenceResponse(
                  "product_name",
                  SEVERITY_BLOCKING,
                  true,
                  input.name(),
                  record.productName(),
                  "RECALL_MATCHED",
                  "국내 리콜 기록과 상품명이 일치하는 제품으로 확인되었습니다."));
        } else {
          anyIndeterminate = true;
        }
      } else if (sellerModels.isEmpty() && sellerCert == null) {
        anyIndeterminate = true;
      }
    }

    if (anyMatched) {
      return new RecallMatchOutcome(MATCH_MATCH, true, List.copyOf(differences));
    }
    if (anyIndeterminate) {
      return new RecallMatchOutcome(MATCH_INDETERMINATE, null, List.of());
    }
    return new RecallMatchOutcome(MATCH_MISMATCH, false, List.of());
  }

  private RecallMatchOutcome evaluateForeignRecallMatches(
      NormalizedInput input, List<ForeignRecallOfficialRecordResponse> records) {
    Set<String> sellerModels = collectNormalizedSellerModels(input);
    String sellerProduct = SafetyKoreaRecordNormalizer.normalizeForComparison(input.name());

    boolean anyMatched = false;
    boolean anyIndeterminate = false;
    List<CheckDifferenceResponse> differences = new ArrayList<>();

    for (ForeignRecallOfficialRecordResponse record : records) {
      boolean modelMatch =
          !sellerModels.isEmpty()
              && record.modelNames().stream()
                  .map(SafetyKoreaRecordNormalizer::normalizeForComparison)
                  .anyMatch(m -> m != null && sellerModels.contains(m));

      if (modelMatch) {
        anyMatched = true;
        differences.add(
            new CheckDifferenceResponse(
                "model_name",
                SEVERITY_BLOCKING,
                true,
                input.modelName() != null ? input.modelName() : input.derivativeModel(),
                record.modelNameRaw(),
                "RECALL_MATCHED",
                "국외 리콜 기록과 일치하는 모델로 확인되었습니다."));
        continue;
      }

      if (record.modelNames().isEmpty()) {
        String officialProduct =
            SafetyKoreaRecordNormalizer.normalizeForComparison(record.productName());
        if (sellerProduct != null && sellerProduct.equals(officialProduct)) {
          anyMatched = true;
          differences.add(
              new CheckDifferenceResponse(
                  "product_name",
                  SEVERITY_BLOCKING,
                  true,
                  input.name(),
                  record.productName(),
                  "RECALL_MATCHED",
                  "국외 리콜 기록과 상품명이 일치하는 제품으로 확인되었습니다."));
        } else {
          anyIndeterminate = true;
        }
      } else if (sellerModels.isEmpty()) {
        anyIndeterminate = true;
      }
    }

    if (anyMatched) {
      return new RecallMatchOutcome(MATCH_MATCH, true, List.copyOf(differences));
    }
    if (anyIndeterminate) {
      return new RecallMatchOutcome(MATCH_INDETERMINATE, null, List.of());
    }
    return new RecallMatchOutcome(MATCH_MISMATCH, false, List.of());
  }

  private List<SafetyKoreaQueryCondition> buildDomesticRecallConditions(NormalizedInput input) {
    List<SafetyKoreaQueryCondition> conditions = new ArrayList<>();
    if (input.certificationNumber() != null) {
      conditions.add(new SafetyKoreaQueryCondition("certNum", input.certificationNumber()));
    }
    if (hasMinLength(input.modelName(), 2)) {
      conditions.add(new SafetyKoreaQueryCondition("recallModelName", input.modelName()));
    }
    if (hasMinLength(input.derivativeModel(), 2)
        && !input.derivativeModel().equalsIgnoreCase(input.modelName())) {
      conditions.add(new SafetyKoreaQueryCondition("recallModelName", input.derivativeModel()));
    }
    if (conditions.isEmpty() && hasMinLength(input.name(), 2)) {
      conditions.add(new SafetyKoreaQueryCondition("recallProductName", input.name()));
    }
    return List.copyOf(conditions);
  }

  private List<SafetyKoreaQueryCondition> buildForeignRecallConditions(NormalizedInput input) {
    List<SafetyKoreaQueryCondition> conditions = new ArrayList<>();
    if (hasMinLength(input.modelName(), 2)) {
      conditions.add(new SafetyKoreaQueryCondition("recallModelName", input.modelName()));
    }
    if (hasMinLength(input.derivativeModel(), 2)
        && !input.derivativeModel().equalsIgnoreCase(input.modelName())) {
      conditions.add(new SafetyKoreaQueryCondition("recallModelName", input.derivativeModel()));
    }
    if (conditions.isEmpty() && hasMinLength(input.name(), 2)) {
      conditions.add(new SafetyKoreaQueryCondition("recallProductName", input.name()));
    }
    return List.copyOf(conditions);
  }

  private static boolean isCertificationDivisionCompatible(
      CertificationType certificationType, String certDivision) {
    if (certDivision == null) {
      return true;
    }
    return switch (certificationType) {
      case SAFETY_CERTIFICATION -> certDivision.contains("안전인증");
      case SAFETY_CONFIRMATION -> certDivision.contains("안전확인");
      case SUPPLIER_CONFORMITY, NOT_APPLICABLE -> true;
    };
  }

  private static Set<String> collectNormalizedSellerModels(NormalizedInput input) {
    Set<String> models = new LinkedHashSet<>();
    String m1 = SafetyKoreaRecordNormalizer.normalizeForComparison(input.modelName());
    if (m1 != null) {
      models.add(m1);
    }
    String m2 = SafetyKoreaRecordNormalizer.normalizeForComparison(input.derivativeModel());
    if (m2 != null) {
      models.add(m2);
    }
    return models;
  }

  private static boolean hasMinorDifferences(ProductCertificationCheckResponse certCheck) {
    return certCheck.differences().stream().anyMatch(diff -> !diff.blocking());
  }

  private NormalizedInput validateAndNormalizeInput(
      ProductCheckRequest request,
      ValidatedCategoryPolicy policy,
      CategoryCertificationType certPolicy,
      Long categoryId) {
    List<FieldErrorItem> errors = new ArrayList<>();

    String name = trimToNull(request.name());
    if (name == null) {
      errors.add(new FieldErrorItem("name", "REQUIRED", "상품명은 필수입니다."));
    } else if (name.codePointCount(0, name.length()) > 200) {
      errors.add(new FieldErrorItem("name", "MAX_LENGTH_EXCEEDED", "상품명은 200자 이하로 입력해 주세요."));
    }

    String modelName = trimToNull(request.modelName());
    boolean modelRequired =
        certPolicy.matchRequired() || isSourceFieldRequired(policy, "model_name");
    if (modelName == null && modelRequired) {
      errors.add(new FieldErrorItem("model_name", "REQUIRED", "모델명은 필수입니다."));
    } else if (modelName != null && modelName.codePointCount(0, modelName.length()) > 200) {
      errors.add(new FieldErrorItem("model_name", "MAX_LENGTH_EXCEEDED", "모델명은 200자 이하로 입력해 주세요."));
    }

    String derivativeModel = trimToNull(request.derivativeModel());
    if (derivativeModel != null
        && derivativeModel.codePointCount(0, derivativeModel.length()) > 200) {
      errors.add(
          new FieldErrorItem(
              "derivative_model", "MAX_LENGTH_EXCEEDED", "파생모델명은 200자 이하로 입력해 주세요."));
    }

    String manufacturer = trimToNull(request.manufacturer());
    if (manufacturer == null && isSourceFieldRequired(policy, "manufacturer")) {
      errors.add(new FieldErrorItem("manufacturer", "REQUIRED", "제조사명은 필수입니다."));
    } else if (manufacturer != null
        && manufacturer.codePointCount(0, manufacturer.length()) > 100) {
      errors.add(
          new FieldErrorItem("manufacturer", "MAX_LENGTH_EXCEEDED", "제조사명은 100자 이하로 입력해 주세요."));
    }

    String certNumber = trimToNull(request.certificationNumber());
    if (certPolicy.numberRequired() && certNumber == null) {
      errors.add(new FieldErrorItem("certification_number", "REQUIRED", "인증번호는 필수입니다."));
    } else if (certNumber != null && certNumber.codePointCount(0, certNumber.length()) > 100) {
      errors.add(
          new FieldErrorItem(
              "certification_number", "MAX_LENGTH_EXCEEDED", "인증번호는 100자 이하로 입력해 주세요."));
    }

    if (!errors.isEmpty()) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "입력값을 확인해 주세요.", errors);
    }

    return new NormalizedInput(
        categoryId,
        name,
        modelName,
        derivativeModel,
        manufacturer,
        certPolicy.certificationType(),
        certNumber);
  }

  private static boolean isSourceFieldRequired(ValidatedCategoryPolicy policy, String sourceField) {
    for (ParsedFieldDefinition field : policy.productFields()) {
      if (sourceField.equals(field.sourceField()) && field.required()) {
        return true;
      }
    }
    return false;
  }

  private static Long parsePositiveCategoryId(String rawCategoryId) {
    String trimmed = rawCategoryId == null ? "" : rawCategoryId.trim();
    if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem("category_id", "INVALID_FORMAT", "양의 정수 품목 ID를 입력해 주세요.")));
    }
    try {
      return Long.parseLong(trimmed);
    } catch (NumberFormatException ex) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem("category_id", "INVALID_FORMAT", "허용 범위를 벗어난 품목 ID입니다.")));
    }
  }

  private static CertificationType parseCertificationType(String rawCertificationType) {
    CertificationType parsed = CertificationType.fromCodeOrNull(rawCertificationType);
    if (parsed == null) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(
              new FieldErrorItem("certification_type", "INVALID_VALUE", "유효한 인증 유형을 선택해 주세요.")));
    }
    return parsed;
  }

  private static boolean hasMinLength(String value, int minLength) {
    return value != null && value.codePointCount(0, value.length()) >= minLength;
  }

  private static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private record NormalizedInput(
      Long categoryId,
      String name,
      String modelName,
      String derivativeModel,
      String manufacturer,
      CertificationType certificationType,
      String certificationNumber) {}

  private record RecallMatchOutcome(
      String matchStatus, Boolean restrictionFound, List<CheckDifferenceResponse> differences) {}
}
