package com.ssafy.market.sale.service;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.PublicSellerProfileView;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.meta.mapper.CategoryPolicyMapper;
import com.ssafy.market.order.domain.ProductCheckSnapshot;
import com.ssafy.market.order.domain.ProductLockTarget;
import com.ssafy.market.order.service.ProductRestrictionChecker;
import com.ssafy.market.sale.domain.MemberSaleUsageRecord;
import com.ssafy.market.sale.domain.ProductCheckRecord;
import com.ssafy.market.sale.domain.ProductGalleryImageRecord;
import com.ssafy.market.sale.domain.PublicSaleDetailRecord;
import com.ssafy.market.sale.domain.SaleDetailDisplayStatus;
import com.ssafy.market.sale.dto.response.CertificationCheckResponse;
import com.ssafy.market.sale.dto.response.CertificationSellerInputResponse;
import com.ssafy.market.sale.dto.response.CheckSourceResponse;
import com.ssafy.market.sale.dto.response.RecallCheckResponse;
import com.ssafy.market.sale.dto.response.RecallScopeCheckResponse;
import com.ssafy.market.sale.dto.response.SaleCertificationResponse;
import com.ssafy.market.sale.dto.response.SaleDetailResponse;
import com.ssafy.market.sale.dto.response.SaleFileImageResponse;
import com.ssafy.market.sale.dto.response.SaleNoticeFieldResponse;
import com.ssafy.market.sale.dto.response.SaleNoticeResponse;
import com.ssafy.market.sale.dto.response.SaleProductDetailResponse;
import com.ssafy.market.sale.dto.response.SaleViewerContextResponse;
import com.ssafy.market.sale.mapper.PublicSaleDetailMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@Profile("!bootstrap")
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PublicSaleDetailService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final DateTimeFormatter YEAR_MONTH_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM");
  private static final String CHECK_KIND_CERTIFICATION = "CERTIFICATION";
  private static final String CHECK_KIND_RECALL = "RECALL";
  private static final String ATTRIBUTE_VALUES_PREFIX = "attribute_values.";
  private static final String NOTICE_VALUES_PREFIX = "notice_values.";
  private static final List<String> DEFAULT_CERTIFICATION_GUIDANCE =
      List.of("조회 시점의 공공 데이터를 보여 주며 제품의 안전을 보장하지 않습니다.", "조회 결과가 없거나 오류·미지원인 경우 인증 완료로 표시하지 않습니다.");

  private final PublicSaleDetailMapper publicSaleDetailMapper;
  private final CategoryPolicyMapper categoryPolicyMapper;
  private final ProductRestrictionChecker productRestrictionChecker;
  private final JsonMapper jsonMapper;
  private final Clock clock;

  /** PUBLIC-03: 공개 상품 상세·갤러리·설명·업체 공개 정보 및 선택적 MEMBER 구매 문맥 조회. */
  public SaleDetailResponse getSaleDetail(String rawSaleId, AuthenticatedMember member) {
    long saleId = parsePositiveSaleId(rawSaleId);
    PublicSaleDetailRecord sale = loadSaleDetail(saleId);

    List<ProductGalleryImageRecord> galleryRecords;
    List<ProductCheckRecord> checkRecords;
    try {
      galleryRecords = publicSaleDetailMapper.findProductGalleryImages(sale.productId());
      checkRecords = publicSaleDetailMapper.findProductChecks(sale.productId());
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "상품 상세 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    boolean restricted = isRestricted(sale, checkRecords);
    LocalDateTime now =
        LocalDateTime.ofInstant(Instant.now(clock).truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    int remainingQuantity = sale.remainingQuantity();
    SaleDetailDisplayStatus displayStatus =
        SaleDetailDisplayStatus.resolve(
            restricted, sale.startsAt(), sale.endsAt(), remainingQuantity, now);

    List<SaleFileImageResponse> gallery =
        galleryRecords.stream().map(SaleFileImageResponse::from).toList();
    List<String> galleryImageIds = gallery.stream().map(SaleFileImageResponse::id).toList();
    SaleFileImageResponse representativeImage = gallery.isEmpty() ? null : gallery.getFirst();

    PublicSellerProfileView seller =
        new PublicSellerProfileView(
            String.valueOf(sale.sellerId()),
            sale.sellerDisplayName(),
            sale.sellerIntroduction(),
            sale.sellerCustomerPhone(),
            sale.sellerStoreUrl());

    SaleProductDetailResponse product =
        new SaleProductDetailResponse(
            String.valueOf(sale.productId()),
            String.valueOf(sale.categoryId()),
            sale.productName(),
            sale.modelName(),
            sale.sellerSku(),
            sale.brand(),
            sale.manufacturer(),
            formatManufacturedDate(sale.manufacturedOn(), sale.manufactureDatePrecision()),
            sale.manufactureDatePrecision(),
            parseJsonObjectToMap(sale.attributeValuesJson()),
            parseJsonObjectToMap(sale.noticeValuesJson()),
            sale.qualityAssurance(),
            parseJsonNode(sale.descriptionDocJson()),
            sale.certificationType(),
            sale.certificationNumber(),
            galleryImageIds,
            gallery);

    SaleViewerContextResponse viewer =
        resolveViewerContext(sale, displayStatus, remainingQuantity, member);

    return new SaleDetailResponse(
        String.valueOf(sale.saleId()),
        String.valueOf(sale.productId()),
        sale.title(),
        String.valueOf(sale.categoryId()),
        seller,
        representativeImage,
        sale.unitPrice(),
        sale.deliveryFee(),
        formatTimestamp(sale.startsAt()),
        formatTimestamp(sale.endsAt()),
        displayStatus.name(),
        remainingQuantity,
        product,
        sale.perMemberLimit(),
        sale.dispatchNotice(),
        viewer);
  }

  /** PUBLIC-04: 품목별 상품정보 고시 조회. 기본 필드 + 추가값에서 조합하며 인증 결과로 대체하지 않는다. */
  public SaleNoticeResponse getSaleNotice(String rawSaleId) {
    long saleId = parsePositiveSaleId(rawSaleId);
    PublicSaleDetailRecord sale = loadSaleDetail(saleId);

    List<CategoryNoticeField> noticeFieldDefinitions;
    try {
      noticeFieldDefinitions = categoryPolicyMapper.findNoticeFieldsByCategoryId(sale.categoryId());
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "상품정보 고시를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    Map<String, Object> attributeValues = parseJsonObjectToMap(sale.attributeValuesJson());
    Map<String, Object> noticeValues = parseJsonObjectToMap(sale.noticeValuesJson());

    String noticeGroupCode =
        noticeFieldDefinitions.isEmpty()
            ? null
            : noticeFieldDefinitions.getFirst().noticeGroupCode();

    List<SaleNoticeFieldResponse> fields = new ArrayList<>(noticeFieldDefinitions.size());
    for (CategoryNoticeField definition : noticeFieldDefinitions) {
      String resolvedSourceField =
          definition.sourceField() == null || definition.sourceField().isBlank()
              ? NOTICE_VALUES_PREFIX + definition.fieldKey()
              : definition.sourceField();
      String value = resolveNoticeFieldValue(definition, sale, attributeValues, noticeValues);
      fields.add(
          new SaleNoticeFieldResponse(
              definition.fieldKey(), definition.label(), value, resolvedSourceField));
    }

    return new SaleNoticeResponse(
        String.valueOf(sale.saleId()),
        noticeGroupCode,
        List.copyOf(fields),
        sale.qualityAssurance());
  }

  /** PUBLIC-05: 저장된 공식 인증·국내외 리콜 조회 결과 반환. GET 요청에서 외부 재조회를 수행하지 않는다. */
  public SaleCertificationResponse getSaleCertification(String rawSaleId) {
    long saleId = parsePositiveSaleId(rawSaleId);
    PublicSaleDetailRecord sale = loadSaleDetail(saleId);

    List<ProductCheckRecord> checkRecords;
    try {
      checkRecords = publicSaleDetailMapper.findProductChecks(sale.productId());
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "인증·리콜 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    CertificationSellerInputResponse sellerInput =
        new CertificationSellerInputResponse(
            String.valueOf(sale.categoryId()),
            sale.productName(),
            sale.modelName(),
            sale.manufacturer(),
            sale.certificationType(),
            sale.certificationNumber());

    List<Object> checks = new ArrayList<>(checkRecords.size());
    for (ProductCheckRecord record : checkRecords) {
      if (CHECK_KIND_CERTIFICATION.equals(record.checkKind())) {
        checks.add(toCertificationCheckResponse(record));
      } else if (CHECK_KIND_RECALL.equals(record.checkKind())) {
        checks.add(toRecallCheckResponse(record));
      }
    }

    return new SaleCertificationResponse(
        String.valueOf(sale.saleId()),
        sellerInput,
        List.copyOf(checks),
        DEFAULT_CERTIFICATION_GUIDANCE);
  }

  private PublicSaleDetailRecord loadSaleDetail(long saleId) {
    try {
      return publicSaleDetailMapper
          .findSaleDetailById(saleId)
          .orElseThrow(
              () -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND, "판매 상품을 찾을 수 없습니다."));
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "상품 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }
  }

  private boolean isRestricted(PublicSaleDetailRecord sale, List<ProductCheckRecord> checkRecords) {
    ProductLockTarget target =
        new ProductLockTarget(
            sale.productId(),
            sale.categoryId(),
            sale.certificationType(),
            sale.allowCertEmpty(),
            sale.allowUnsupported(),
            sale.matchRequired());
    List<ProductCheckSnapshot> snapshots =
        checkRecords.stream()
            .map(check ->
                new ProductCheckSnapshot(
                    check.checkKind(),
                    check.resultStatus(),
                    check.matchStatus(),
                    check.restrictionFound()))
            .toList();
    return productRestrictionChecker.isRestricted(target, snapshots);
  }

  private SaleViewerContextResponse resolveViewerContext(
      PublicSaleDetailRecord sale,
      SaleDetailDisplayStatus displayStatus,
      int remainingQuantity,
      AuthenticatedMember member) {
    if (member == null) {
      return null;
    }
    if (member.role() != MemberRole.MEMBER) {
      return new SaleViewerContextResponse(
          null, null, List.of(), "ROLE_NOT_ALLOWED", member.role().name());
    }

    MemberSaleUsageRecord usage;
    List<Long> pendingOrderIdsRaw;
    try {
      usage =
          publicSaleDetailMapper
              .findMemberSaleUsage(sale.saleId(), member.id())
              .orElse(new MemberSaleUsageRecord(0, 0));
      pendingOrderIdsRaw = publicSaleDetailMapper.findPendingOrderIds(sale.saleId(), member.id());
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "구매 가능 정보를 불러올 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    int remainingLimit = Math.max(0, sale.perMemberLimit() - usage.totalUsed());
    int purchasableQuantity =
        displayStatus == SaleDetailDisplayStatus.ON_SALE
            ? Math.min(remainingQuantity, remainingLimit)
            : 0;
    List<String> pendingOrderIds = pendingOrderIdsRaw.stream().map(String::valueOf).toList();
    String action =
        resolveMemberAction(
            displayStatus, remainingQuantity, remainingLimit, purchasableQuantity, pendingOrderIds);

    return new SaleViewerContextResponse(
        remainingLimit, purchasableQuantity, pendingOrderIds, action, MemberRole.MEMBER.name());
  }

  private String resolveMemberAction(
      SaleDetailDisplayStatus displayStatus,
      int remainingQuantity,
      int remainingLimit,
      int purchasableQuantity,
      List<String> pendingOrderIds) {
    if (!pendingOrderIds.isEmpty()) {
      return "CHECK_ORDER";
    }
    return switch (displayStatus) {
      case RESTRICTED -> "RESTRICTED";
      case ENDED -> "ENDED";
      case SCHEDULED -> "SCHEDULED";
      case SOLD_OUT -> "SOLD_OUT";
      case ON_SALE -> {
        if (remainingQuantity <= 0) {
          yield "SOLD_OUT";
        }
        if (remainingLimit <= 0 || purchasableQuantity <= 0) {
          yield "LIMIT_REACHED";
        }
        yield "BUY";
      }
    };
  }

  private String resolveNoticeFieldValue(
      CategoryNoticeField definition,
      PublicSaleDetailRecord sale,
      Map<String, Object> attributeValues,
      Map<String, Object> noticeValues) {
    String sourceField = definition.sourceField();
    if (sourceField == null || sourceField.isBlank()) {
      return toDisplayString(noticeValues.get(definition.fieldKey()));
    }
    if (sourceField.startsWith(ATTRIBUTE_VALUES_PREFIX)) {
      String key = sourceField.substring(ATTRIBUTE_VALUES_PREFIX.length());
      return toDisplayString(attributeValues.get(key));
    }
    if (sourceField.startsWith(NOTICE_VALUES_PREFIX)) {
      String key = sourceField.substring(NOTICE_VALUES_PREFIX.length());
      return toDisplayString(noticeValues.get(key));
    }
    return switch (sourceField) {
      case "name" -> trimToNull(sale.productName());
      case "model_name" -> trimToNull(sale.modelName());
      case "derivative_model" -> trimToNull(sale.derivativeModel());
      case "seller_sku" -> trimToNull(sale.sellerSku());
      case "brand" -> trimToNull(sale.brand());
      case "manufacturer" -> trimToNull(sale.manufacturer());
      case "manufactured_on" ->
          formatManufacturedDate(sale.manufacturedOn(), sale.manufactureDatePrecision());
      case "certification_type" -> trimToNull(sale.certificationType());
      case "certification_number" -> trimToNull(sale.certificationNumber());
      case "quality_assurance" -> trimToNull(sale.qualityAssurance());
      default -> toDisplayString(noticeValues.get(definition.fieldKey()));
    };
  }

  private CertificationCheckResponse toCertificationCheckResponse(ProductCheckRecord record) {
    JsonNode resultData = parseJsonNode(record.resultDataJson());
    CheckSourceResponse source =
        extractSource(resultData == null ? null : resultData.get("source"));
    List<JsonNode> officialRecords =
        extractArray(resultData == null ? null : resultData.get("official_records"));
    List<JsonNode> differences =
        extractArray(resultData == null ? null : resultData.get("differences"));

    return new CertificationCheckResponse(
        CHECK_KIND_CERTIFICATION,
        record.resultStatus(),
        record.matchStatus(),
        formatTimestamp(record.checkedAt()),
        record.restrictionFound(),
        source,
        officialRecords,
        differences);
  }

  private RecallCheckResponse toRecallCheckResponse(ProductCheckRecord record) {
    JsonNode resultData = parseJsonNode(record.resultDataJson());
    RecallScopeCheckResponse domestic =
        extractRecallScope(resultData == null ? null : resultData.get("domestic"));
    RecallScopeCheckResponse foreign =
        extractRecallScope(resultData == null ? null : resultData.get("foreign"));

    return new RecallCheckResponse(
        CHECK_KIND_RECALL,
        record.resultStatus(),
        record.matchStatus(),
        formatTimestamp(record.checkedAt()),
        record.restrictionFound(),
        domestic,
        foreign);
  }

  private RecallScopeCheckResponse extractRecallScope(JsonNode scopeNode) {
    if (scopeNode == null || !scopeNode.isObject()) {
      return null;
    }
    String resultStatus = textOrNull(scopeNode.get("result_status"));
    String matchStatus = textOrNull(scopeNode.get("match_status"));
    Boolean restrictionFound = booleanOrNull(scopeNode.get("restriction_found"));
    String checkedAt = textOrNull(scopeNode.get("checked_at"));
    CheckSourceResponse source = extractSource(scopeNode.get("source"));
    List<JsonNode> officialRecords = extractArray(scopeNode.get("official_records"));
    List<JsonNode> differences = extractArray(scopeNode.get("differences"));

    return new RecallScopeCheckResponse(
        resultStatus,
        matchStatus,
        restrictionFound,
        checkedAt,
        source,
        officialRecords,
        differences);
  }

  private CheckSourceResponse extractSource(JsonNode sourceNode) {
    if (sourceNode == null || !sourceNode.isObject()) {
      return null;
    }
    String provider = textOrNull(sourceNode.get("provider"));
    String apiId = textOrNull(sourceNode.get("api_id"));
    String endpoint = textOrNull(sourceNode.get("endpoint"));
    String displayName = textOrNull(sourceNode.get("display_name"));
    String externalResultCode = textOrNull(sourceNode.get("external_result_code"));
    if (provider == null && apiId == null && displayName == null) {
      return null;
    }
    return new CheckSourceResponse(provider, apiId, endpoint, displayName, externalResultCode);
  }

  private List<JsonNode> extractArray(JsonNode arrayNode) {
    if (arrayNode == null || !arrayNode.isArray()) {
      return List.of();
    }
    List<JsonNode> items = new ArrayList<>(arrayNode.size());
    for (JsonNode element : arrayNode) {
      if (element != null && !element.isNull()) {
        items.add(element);
      }
    }
    return List.copyOf(items);
  }

  private Map<String, Object> parseJsonObjectToMap(String rawJson) {
    JsonNode node = parseJsonNode(rawJson);
    if (node == null || !node.isObject()) {
      return Map.of();
    }
    Map<String, Object> result = new LinkedHashMap<>();
    for (Map.Entry<String, JsonNode> entry : node.properties()) {
      result.put(entry.getKey(), jsonNodeToJavaValue(entry.getValue()));
    }
    return Collections.unmodifiableMap(result);
  }

  private Object jsonNodeToJavaValue(JsonNode value) {
    if (value == null || value.isNull()) {
      return null;
    }
    if (value.isString()) {
      return value.asString();
    }
    if (value.isBoolean()) {
      return value.asBoolean();
    }
    if (value.isIntegralNumber()) {
      return value.asLong();
    }
    if (value.isFloatingPointNumber()) {
      return value.asDouble();
    }
    return value;
  }

  private JsonNode parseJsonNode(String rawJson) {
    if (rawJson == null || rawJson.isBlank()) {
      return null;
    }
    try {
      return jsonMapper.readTree(rawJson);
    } catch (JacksonException ex) {
      return null;
    }
  }

  private String formatManufacturedDate(LocalDate manufacturedOn, String precision) {
    if (manufacturedOn == null) {
      return null;
    }
    if ("MONTH".equals(precision)) {
      return manufacturedOn.format(YEAR_MONTH_FORMATTER);
    }
    return manufacturedOn.format(DateTimeFormatter.ISO_LOCAL_DATE);
  }

  private String formatTimestamp(LocalDateTime dateTime) {
    if (dateTime == null) {
      return null;
    }
    return ServerTime.format(dateTime.toInstant(ZoneOffset.UTC));
  }

  private String textOrNull(JsonNode node) {
    if (node == null || node.isNull()) {
      return null;
    }
    String value = node.asString();
    return trimToNull(value);
  }

  private Boolean booleanOrNull(JsonNode node) {
    if (node == null || node.isNull() || !node.isBoolean()) {
      return null;
    }
    return node.asBoolean();
  }

  private String toDisplayString(Object value) {
    if (value == null) {
      return null;
    }
    return trimToNull(String.valueOf(value));
  }

  private String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long parsePositiveSaleId(String rawSaleId) {
    String trimmed = rawSaleId == null ? "" : rawSaleId.trim();
    if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem("sale_id", "INVALID_FORMAT", "양의 정수 판매 ID를 입력해 주세요.")));
    }
    try {
      return Long.parseLong(trimmed);
    } catch (NumberFormatException ex) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem("sale_id", "INVALID_FORMAT", "허용 범위를 벗어난 판매 ID입니다.")));
    }
  }
}
