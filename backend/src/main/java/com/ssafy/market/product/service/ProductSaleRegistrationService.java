package com.ssafy.market.product.service;

import com.ssafy.market.auth.domain.SellerProfileRecord;
import com.ssafy.market.auth.mapper.SellerProfileMapper;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.masking.PublicSellerProfileView;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.file.domain.FilePurpose;
import com.ssafy.market.file.domain.StoredFileRecord;
import com.ssafy.market.file.mapper.FileMapper;
import com.ssafy.market.meta.domain.CategoryCertificationType;
import com.ssafy.market.meta.domain.CertificationType;
import com.ssafy.market.meta.domain.DatePrecision;
import com.ssafy.market.meta.domain.ProductPolicySubmission;
import com.ssafy.market.meta.domain.ValidatedCategoryPolicy;
import com.ssafy.market.meta.error.MetaErrorCode;
import com.ssafy.market.meta.service.CategoryPolicyService;
import com.ssafy.market.meta.service.CategoryPolicyValidator;
import com.ssafy.market.product.domain.ProductCheckInsertRow;
import com.ssafy.market.product.domain.ProductEditTarget;
import com.ssafy.market.product.domain.ProductImageInsertRow;
import com.ssafy.market.product.domain.ProductInsertCommand;
import com.ssafy.market.product.domain.SaleEditTarget;
import com.ssafy.market.product.domain.SaleInsertCommand;
import com.ssafy.market.product.domain.ValidatedTiptapDescription;
import com.ssafy.market.product.dto.request.ProductRegistrationInput;
import com.ssafy.market.product.dto.request.ProductSaleRegisterRequest;
import com.ssafy.market.product.dto.request.ProductSaleReplaceRequest;
import com.ssafy.market.product.dto.request.SaleRegistrationInput;
import com.ssafy.market.product.dto.response.ProductCertificationCheckResponse;
import com.ssafy.market.product.dto.response.ProductCheckAssessmentResponse;
import com.ssafy.market.product.dto.response.ProductRecallCheckResponse;
import com.ssafy.market.product.dto.response.SellerSaleRegistrationResponse;
import com.ssafy.market.product.error.ProductErrorCode;
import com.ssafy.market.product.mapper.ProductRegistrationMapper;
import com.ssafy.market.sale.domain.SaleDetailDisplayStatus;
import com.ssafy.market.sale.dto.response.SaleFileImageResponse;
import com.ssafy.market.sale.dto.response.SaleProductDetailResponse;
import com.ssafy.market.sale.dto.response.SaleViewerContextResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
public class ProductSaleRegistrationService {

  private static final Pattern POSITIVE_ID_PATTERN = Pattern.compile("^[1-9][0-9]*$");
  private static final DateTimeFormatter YEAR_MONTH_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM");

  private static final int MAX_NAME_LENGTH = 100;
  private static final int MAX_MODEL_LENGTH = 200;
  private static final int MAX_SKU_BRAND_LENGTH = 100;
  private static final int MAX_MANUFACTURER_LENGTH = 200;
  private static final int MAX_QUALITY_ASSURANCE_LENGTH = 2000;
  private static final int MAX_CERT_NUMBER_LENGTH = 100;
  private static final int MAX_DISPATCH_NOTICE_LENGTH = 1000;
  private static final int MIN_GALLERY_IMAGES = 1;
  private static final int MAX_GALLERY_IMAGES = 10;

  private static final long MIN_MONEY = 0L;
  private static final long MAX_MONEY = 10_000_000L;
  private static final int MIN_SUPPLY_QUANTITY = 0;
  private static final int MAX_SUPPLY_QUANTITY = 10_000;
  private static final int MIN_PER_MEMBER_LIMIT = 0;
  private static final int MAX_PER_MEMBER_LIMIT = 100;
  private static final long MAX_FILE_BYTE_SIZE = 5_242_880L;

  private static final Set<String> ALLOWED_IMAGE_MIME_TYPES = Set.of("image/jpeg", "image/png");
  private static final Set<String> FORBIDDEN_NOTICE_PLACEHOLDERS =
      Set.of("상세참조", "상세페이지참조", "상세설명참조", "상품상세참조", "상품상세설명참조");
  private static final Set<String> EXTERNAL_ERROR_BLOCKING_CODES =
      Set.of("CERTIFICATION_LOOKUP_ERROR", "RECALL_LOOKUP_ERROR");

  private final CategoryPolicyService categoryPolicyService;
  private final CategoryPolicyValidator categoryPolicyValidator;
  private final TiptapDescriptionValidator tiptapDescriptionValidator;
  private final ProductCheckService productCheckService;
  private final FileMapper fileMapper;
  private final SellerProfileMapper sellerProfileMapper;
  private final ProductRegistrationMapper productRegistrationMapper;
  private final TransactionOperations transactionOperations;
  private final JsonMapper jsonMapper;
  private final Clock clock;

  /** PRODUCT-03: 8단계 전체 입력 검증 → 공식 인증·리콜 최종 재검사 → 상품·판매·이미지·검사 원자 저장. */
  public SellerSaleRegistrationResponse register(
      long sellerId, ProductSaleRegisterRequest request) {
    if (request == null || request.product() == null || request.sale() == null) {
      List<FieldErrorItem> errors = new ArrayList<>();
      if (request == null || request.product() == null) {
        errors.add(new FieldErrorItem("product", "REQUIRED", "상품 정보는 필수입니다."));
      }
      if (request == null || request.sale() == null) {
        errors.add(new FieldErrorItem("sale", "REQUIRED", "판매 정보는 필수입니다."));
      }
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "입력값을 확인해 주세요.", errors);
    }

    ProductRegistrationInput productInput = request.product();
    SaleRegistrationInput saleInput = request.sale();

    long categoryId = parsePositiveId(productInput.categoryId(), "product.category_id");
    ValidatedCategoryPolicy policy = categoryPolicyService.loadValidatedPolicy(categoryId);
    categoryPolicyValidator.assertRegistrationReady(policy);

    ValidatedProductInput validatedProduct = validateProduct(productInput, policy);
    ValidatedTiptapDescription validatedDescription =
        tiptapDescriptionValidator.validate(productInput.descriptionDoc());
    ValidatedSaleInput validatedSale = validateSale(saleInput, nowUtc());

    // Fail fast on seller profile and file ownership/purpose before calling external APIs.
    SellerProfileRecord sellerProfile = loadSellerProfile(sellerId);
    verifyAndOrderFiles(
        sellerId, validatedProduct.galleryImageIds(), validatedDescription.distinctImageFileIds());

    // Execute final official certification & domestic/foreign recall check OUTSIDE DB locks.
    ProductCheckAssessmentResponse assessment =
        productCheckService.assessValidated(
            policy,
            validatedProduct.certPolicy(),
            validatedProduct.name(),
            validatedProduct.modelName(),
            validatedProduct.derivativeModel(),
            validatedProduct.manufacturer(),
            validatedProduct.certificationNumber());

    if (!assessment.registrationAllowed()) {
      throwForFailedCheck(assessment);
    }

    // Persist atomically inside a single DB transaction after re-verifying starts_at & files.
    return transactionOperations.execute(status ->
        persistAtomically(
            sellerId,
            sellerProfile,
            validatedProduct,
            validatedDescription,
            validatedSale,
            assessment));
  }

  /** PRODUCT-05: inspect outside locks, then products → sales → orders and atomic replacement. */
  public SellerSaleRegistrationResponse replace(
      long sellerId, String rawSaleId, ProductSaleReplaceRequest request) {
    long saleId = parsePositiveId(rawSaleId, "sale_id");
    if (request == null
        || request.product() == null
        || request.sale() == null
        || request.productVersion() == null
        || request.productVersion() <= 0
        || request.saleVersion() == null
        || request.saleVersion() <= 0) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "상품·판매 전체 입력과 양쪽 version이 필요합니다.");
    }
    SaleEditTarget initialSale =
        productRegistrationMapper
            .findSaleForEdit(saleId, false)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    ProductEditTarget initialProduct =
        productRegistrationMapper
            .findProductForEdit(initialSale.productId(), false)
            .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
    assertEditable(sellerId, initialProduct, initialSale, request, false);

    long categoryId = parsePositiveId(request.product().categoryId(), "product.category_id");
    ValidatedCategoryPolicy policy = categoryPolicyService.loadValidatedPolicy(categoryId);
    categoryPolicyValidator.assertRegistrationReady(policy);
    ValidatedProductInput product = validateProduct(request.product(), policy);
    ValidatedTiptapDescription description =
        tiptapDescriptionValidator.validate(request.product().descriptionDoc());
    ValidatedSaleInput sale = validateSale(request.sale(), nowUtc());
    SellerProfileRecord seller = loadSellerProfile(sellerId);
    verifyAndOrderFiles(sellerId, product.galleryImageIds(), description.distinctImageFileIds());
    // Never trust a previously saved/client-provided assessment: always check the submitted input.
    ProductCheckAssessmentResponse assessment =
        productCheckService.assessValidated(
            policy,
            product.certPolicy(),
            product.name(),
            product.modelName(),
            product.derivativeModel(),
            product.manufacturer(),
            product.certificationNumber());
    if (!assessment.registrationAllowed()) {
      throwForFailedCheck(assessment);
    }
    return transactionOperations.execute(status -> {
      ProductEditTarget lockedProduct =
          productRegistrationMapper
              .findProductForEdit(initialProduct.id(), true)
              .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
      SaleEditTarget lockedSale =
          productRegistrationMapper
              .findSaleForEdit(saleId, true)
              .orElseThrow(() -> new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND));
      assertEditable(sellerId, lockedProduct, lockedSale, request, true);
      // Revalidate the input basis after the external call and after waiting for both locks.
      ValidatedCategoryPolicy currentPolicy = categoryPolicyService.loadValidatedPolicy(categoryId);
      if (!policy.equals(currentPolicy)) {
        throw new ApiException(
            CommonErrorCode.VERSION_CONFLICT, "품목 정책이 변경되었습니다. 최신 정책으로 다시 검사해 주세요.");
      }
      validateProduct(request.product(), currentPolicy);
      List<StoredFileRecord> gallery =
          verifyAndOrderFiles(
              sellerId, product.galleryImageIds(), description.distinctImageFileIds());
      LocalDateTime now = nowUtc();
      // Recheck time immediately before writing, including the EXISTING start, not only the new
      // one.
      if (!lockedSale.startsAt().isAfter(now)) {
        throw new ApiException(ProductErrorCode.SALE_NOT_EDITABLE);
      }
      validateSale(request.sale(), now);
      ProductInsertCommand productCommand = productCommand(sellerId, product, description);
      productCommand.setId(lockedProduct.id());
      SaleInsertCommand saleCommand = saleCommand(sellerId, lockedProduct.id(), product, sale);
      saleCommand.setId(saleId);
      if (productRegistrationMapper.updateProduct(productCommand, request.productVersion(), now)
              != 1
          || productRegistrationMapper.updateSale(saleCommand, request.saleVersion(), now) != 1) {
        throw new ApiException(CommonErrorCode.VERSION_CONFLICT);
      }
      productRegistrationMapper.deleteProductImages(lockedProduct.id());
      List<ProductImageInsertRow> images = new ArrayList<>();
      for (int i = 0; i < product.galleryImageIds().size(); i++) {
        images.add(
            new ProductImageInsertRow(lockedProduct.id(), product.galleryImageIds().get(i), i));
      }
      productRegistrationMapper.insertProductImages(images);
      productRegistrationMapper.deleteProductDescriptionImages(lockedProduct.id());
      if (!description.distinctImageFileIds().isEmpty()) {
        productRegistrationMapper.insertProductDescriptionImages(
            lockedProduct.id(), description.distinctImageFileIds());
      }
      productRegistrationMapper.deleteProductChecks(lockedProduct.id());
      List<ProductCheckInsertRow> checks = buildProductCheckRows(lockedProduct.id(), assessment);
      if (!checks.isEmpty()) {
        productRegistrationMapper.insertProductChecks(checks);
      }
      return buildResponse(
          saleId,
          lockedProduct.id(),
          seller,
          product,
          description,
          sale,
          gallery,
          now.toInstant(ZoneOffset.UTC),
          lockedSale.createdAt().toInstant(ZoneOffset.UTC),
          lockedProduct.version() + 1,
          lockedSale.version() + 1);
    });
  }

  private void assertEditable(
      long sellerId,
      ProductEditTarget product,
      SaleEditTarget sale,
      ProductSaleReplaceRequest request,
      boolean lock) {
    if (sale.sellerId() != sellerId
        || product.sellerId() != sellerId
        || sale.productId() != product.id()) {
      throw new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
    }
    if (!sale.startsAt().isAfter(nowUtc())
        || sale.heldQuantity() != 0
        || sale.soldQuantity() != 0
        || productRegistrationMapper.findOrderForEdit(sale.id(), lock).isPresent()) {
      throw new ApiException(ProductErrorCode.SALE_NOT_EDITABLE);
    }
    if (product.version() != request.productVersion() || sale.version() != request.saleVersion()) {
      throw new ApiException(CommonErrorCode.VERSION_CONFLICT);
    }
  }

  private SellerSaleRegistrationResponse persistAtomically(
      long sellerId,
      SellerProfileRecord sellerProfile,
      ValidatedProductInput product,
      ValidatedTiptapDescription description,
      ValidatedSaleInput sale,
      ProductCheckAssessmentResponse assessment) {
    Instant nowInstant = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    LocalDateTime nowAfterCheck = LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);

    if (!sale.startsAt().isAfter(nowAfterCheck)) {
      throw new ApiException(
          ProductErrorCode.PRODUCT_CHECK_REJECTED,
          "외부 검사 진행 중 판매 시작 시각이 경과하여 등록할 수 없습니다. 판매 시작 시각을 다시 설정해 주세요.",
          List.of(
              new FieldErrorItem(
                  "sale.starts_at", "STARTS_AT_ELAPSED", "판매 시작 시각은 현재 시각 이후여야 합니다.")),
          ErrorAction.EDIT_INPUT,
          Map.of("blocking_codes", List.of("SALE_STARTS_AT_ELAPSED")));
    }

    List<StoredFileRecord> orderedGalleryFiles =
        verifyAndOrderFiles(
            sellerId, product.galleryImageIds(), description.distinctImageFileIds());

    ProductInsertCommand productCommand = productCommand(sellerId, product, description);

    productRegistrationMapper.insertProduct(productCommand);
    Long productId = productCommand.getId();
    if (productId == null) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR, "상품 저장 중 오류가 발생했습니다.");
    }

    List<ProductImageInsertRow> imageRows = new ArrayList<>(product.galleryImageIds().size());
    for (int i = 0; i < product.galleryImageIds().size(); i++) {
      imageRows.add(new ProductImageInsertRow(productId, product.galleryImageIds().get(i), i));
    }
    productRegistrationMapper.insertProductImages(imageRows);

    if (!description.distinctImageFileIds().isEmpty()) {
      productRegistrationMapper.insertProductDescriptionImages(
          productId, description.distinctImageFileIds());
    }

    List<ProductCheckInsertRow> checkRows = buildProductCheckRows(productId, assessment);
    productRegistrationMapper.insertProductChecks(checkRows);

    SaleInsertCommand saleCommand = saleCommand(sellerId, productId, product, sale);

    productRegistrationMapper.insertSale(saleCommand);
    Long saleId = saleCommand.getId();
    if (saleId == null) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR, "판매 저장 중 오류가 발생했습니다.");
    }

    return buildResponse(
        saleId,
        productId,
        sellerProfile,
        product,
        description,
        sale,
        orderedGalleryFiles,
        nowInstant,
        nowInstant,
        1,
        1);
  }

  private ProductInsertCommand productCommand(
      long sellerId, ValidatedProductInput product, ValidatedTiptapDescription description) {
    return new ProductInsertCommand(
        sellerId,
        product.categoryId(),
        product.name(),
        product.modelName(),
        product.derivativeModel(),
        product.sellerSku(),
        product.brand(),
        product.manufacturer(),
        product.manufacturedOn(),
        product.manufactureDatePrecision() == null
            ? null
            : product.manufactureDatePrecision().name(),
        serializeJson(product.attributeValues()),
        serializeJson(product.noticeValues()),
        product.qualityAssurance(),
        description.serializedJson(),
        product.certificationType().name(),
        product.certificationNumber());
  }

  private SaleInsertCommand saleCommand(
      long sellerId, long productId, ValidatedProductInput product, ValidatedSaleInput sale) {
    return new SaleInsertCommand(
        sellerId,
        productId,
        product.name(),
        product.categoryId(),
        sale.unitPrice(),
        sale.supplyQuantity(),
        sale.perMemberLimit(),
        sale.startsAt(),
        sale.endsAt(),
        sale.deliveryFee(),
        sale.dispatchNotice());
  }

  private SellerSaleRegistrationResponse buildResponse(
      long saleId,
      long productId,
      SellerProfileRecord sellerProfile,
      ValidatedProductInput product,
      ValidatedTiptapDescription description,
      ValidatedSaleInput sale,
      List<StoredFileRecord> orderedGalleryFiles,
      Instant persistedAt,
      Instant createdAt,
      int productVersion,
      int saleVersion) {
    List<SaleFileImageResponse> gallery =
        orderedGalleryFiles.stream().map(this::toSaleFileImageResponse).toList();
    List<String> galleryImageIds = gallery.stream().map(SaleFileImageResponse::id).toList();
    SaleFileImageResponse representativeImage = gallery.getFirst();

    PublicSellerProfileView sellerView =
        new PublicSellerProfileView(
            String.valueOf(sellerProfile.memberId()),
            sellerProfile.displayName(),
            sellerProfile.introduction(),
            sellerProfile.customerPhone(),
            sellerProfile.storeUrl());

    SaleProductDetailResponse productDetail =
        new SaleProductDetailResponse(
            String.valueOf(productId),
            String.valueOf(product.categoryId()),
            product.name(),
            product.modelName(),
            product.sellerSku(),
            product.brand(),
            product.manufacturer(),
            formatManufacturedDate(product.manufacturedOn(), product.manufactureDatePrecision()),
            product.manufactureDatePrecision() == null
                ? null
                : product.manufactureDatePrecision().name(),
            product.attributeValues(),
            product.noticeValues(),
            product.qualityAssurance(),
            description.normalizedDoc(),
            product.certificationType().name(),
            product.certificationNumber(),
            galleryImageIds,
            gallery);

    String timestamp = ServerTime.format(persistedAt);
    SaleViewerContextResponse viewer =
        new SaleViewerContextResponse(
            null, null, List.of(), "ROLE_NOT_ALLOWED", MemberRole.SELLER.name());

    return new SellerSaleRegistrationResponse(
        String.valueOf(saleId),
        String.valueOf(productId),
        product.name(),
        String.valueOf(product.categoryId()),
        sellerView,
        representativeImage,
        sale.unitPrice(),
        sale.deliveryFee(),
        formatTimestamp(sale.startsAt()),
        formatTimestamp(sale.endsAt()),
        SaleDetailDisplayStatus.SCHEDULED.name(),
        sale.supplyQuantity(),
        productDetail,
        sale.perMemberLimit(),
        sale.dispatchNotice(),
        viewer,
        productVersion,
        saleVersion,
        sale.supplyQuantity(),
        0,
        0,
        true,
        ServerTime.format(createdAt),
        timestamp);
  }

  private ValidatedProductInput validateProduct(
      ProductRegistrationInput input, ValidatedCategoryPolicy policy) {
    List<FieldErrorItem> errors = new ArrayList<>();

    String name = trimToNull(input.name());
    if (name == null) {
      errors.add(new FieldErrorItem("product.name", "REQUIRED", "상품명은 필수입니다."));
    } else if (codePointLength(name) > MAX_NAME_LENGTH) {
      errors.add(
          new FieldErrorItem("product.name", "MAX_LENGTH_EXCEEDED", "상품명은 100자 이하로 입력해 주세요."));
    }

    String modelName = trimToNull(input.modelName());
    if (modelName != null && codePointLength(modelName) > MAX_MODEL_LENGTH) {
      errors.add(
          new FieldErrorItem(
              "product.model_name", "MAX_LENGTH_EXCEEDED", "모델명은 200자 이하로 입력해 주세요."));
    }

    String derivativeModel = trimToNull(input.derivativeModel());
    if (derivativeModel != null && codePointLength(derivativeModel) > MAX_MODEL_LENGTH) {
      errors.add(
          new FieldErrorItem(
              "product.derivative_model", "MAX_LENGTH_EXCEEDED", "파생모델명은 200자 이하로 입력해 주세요."));
    }

    String sellerSku = trimToNull(input.sellerSku());
    if (sellerSku != null && codePointLength(sellerSku) > MAX_SKU_BRAND_LENGTH) {
      errors.add(
          new FieldErrorItem(
              "product.seller_sku", "MAX_LENGTH_EXCEEDED", "판매자 관리코드는 100자 이하로 입력해 주세요."));
    }

    String brand = trimToNull(input.brand());
    if (brand != null && codePointLength(brand) > MAX_SKU_BRAND_LENGTH) {
      errors.add(
          new FieldErrorItem("product.brand", "MAX_LENGTH_EXCEEDED", "브랜드명은 100자 이하로 입력해 주세요."));
    }

    String manufacturer = trimToNull(input.manufacturer());
    if (manufacturer != null && codePointLength(manufacturer) > MAX_MANUFACTURER_LENGTH) {
      errors.add(
          new FieldErrorItem(
              "product.manufacturer", "MAX_LENGTH_EXCEEDED", "제조사명은 200자 이하로 입력해 주세요."));
    }

    String qualityAssurance = trimToNull(input.qualityAssurance());
    if (qualityAssurance == null) {
      errors.add(new FieldErrorItem("product.quality_assurance", "REQUIRED", "품질보증기준은 필수입니다."));
    } else if (codePointLength(qualityAssurance) > MAX_QUALITY_ASSURANCE_LENGTH) {
      errors.add(
          new FieldErrorItem(
              "product.quality_assurance", "MAX_LENGTH_EXCEEDED", "품질보증기준은 2,000자 이하로 입력해 주세요."));
    }

    String rawManufacturedDate = trimToNull(input.manufacturedDate());
    String rawPrecision = trimToNull(input.manufactureDatePrecision());
    DatePrecision precision = null;
    LocalDate manufacturedOn = null;
    if ((rawManufacturedDate == null) != (rawPrecision == null)) {
      errors.add(
          new FieldErrorItem(
              "product.manufactured_date", "INVALID_PAIR", "제조일자와 제조일자 단위는 함께 입력하거나 모두 비워야 합니다."));
    } else if (rawManufacturedDate != null) {
      precision = DatePrecision.fromCodeOrNull(rawPrecision);
      if (precision == null) {
        errors.add(
            new FieldErrorItem(
                "product.manufacture_date_precision",
                "INVALID_VALUE",
                "제조일자 단위는 DAY 또는 MONTH여야 합니다."));
      } else {
        manufacturedOn = parseManufacturedDate(rawManufacturedDate, precision);
        if (manufacturedOn == null) {
          errors.add(
              new FieldErrorItem(
                  "product.manufactured_date",
                  "INVALID_DATE_FORMAT",
                  precision == DatePrecision.MONTH
                      ? "제조일자는 YYYY-MM(또는 YYYY-MM-01) 형식이어야 합니다."
                      : "제조일자는 YYYY-MM-DD 형식이어야 합니다."));
        }
      }
    }

    CertificationType certificationType =
        CertificationType.fromCodeOrNull(input.certificationType());
    if (certificationType == null) {
      errors.add(
          new FieldErrorItem("product.certification_type", "INVALID_VALUE", "유효한 인증 유형을 선택해 주세요."));
    }

    String certificationNumber = trimToNull(input.certificationNumber());
    if (certificationNumber != null
        && codePointLength(certificationNumber) > MAX_CERT_NUMBER_LENGTH) {
      errors.add(
          new FieldErrorItem(
              "product.certification_number", "MAX_LENGTH_EXCEEDED", "인증번호는 100자 이하로 입력해 주세요."));
    }

    List<Long> galleryImageIds = validateGalleryImageIds(input.galleryImageIds(), errors);

    Map<String, Object> rawAttributes = normalizeJsonMapForValidation(input.attributeValues());
    Map<String, Object> rawNotices = normalizeJsonMapForValidation(input.noticeValues());
    validateNoticePlaceholders(rawNotices, errors);

    if (!errors.isEmpty()) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "입력값을 확인해 주세요.", errors);
    }

    CategoryCertificationType certPolicy =
        policy
            .findCertificationType(certificationType)
            .orElseThrow(() ->
                new ApiException(
                    MetaErrorCode.CATEGORY_POLICY_INVALID, "해당 품목에서 허용되지 않은 인증 유형입니다."));

    if (certPolicy.matchRequired() && modelName == null && derivativeModel == null) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem("product.model_name", "REQUIRED", "모델명은 필수입니다.")));
    }

    Map<String, Object> baseFields = new LinkedHashMap<>();
    putIfNotNull(baseFields, "name", name);
    putIfNotNull(baseFields, "model_name", modelName);
    putIfNotNull(baseFields, "derivative_model", derivativeModel);
    putIfNotNull(baseFields, "seller_sku", sellerSku);
    putIfNotNull(baseFields, "brand", brand);
    putIfNotNull(baseFields, "manufacturer", manufacturer);
    putIfNotNull(baseFields, "manufactured_on", rawManufacturedDate);
    putIfNotNull(baseFields, "certification_type", certificationType.name());
    putIfNotNull(baseFields, "certification_number", certificationNumber);
    putIfNotNull(baseFields, "quality_assurance", qualityAssurance);

    categoryPolicyValidator.validateSubmission(
        policy,
        new ProductPolicySubmission(
            baseFields,
            precision,
            rawAttributes,
            rawNotices,
            certificationType,
            certificationNumber));

    Map<String, Object> normalizedAttributes = stripNullEntries(rawAttributes);
    Map<String, Object> normalizedNotices = stripNullEntries(rawNotices);

    return new ValidatedProductInput(
        policy.category().id(),
        name,
        modelName,
        derivativeModel,
        sellerSku,
        brand,
        manufacturer,
        manufacturedOn,
        precision,
        normalizedAttributes,
        normalizedNotices,
        qualityAssurance,
        certificationType,
        certificationNumber,
        certPolicy,
        galleryImageIds);
  }

  private List<Long> validateGalleryImageIds(List<String> rawIds, List<FieldErrorItem> errors) {
    if (rawIds == null
        || rawIds.size() < MIN_GALLERY_IMAGES
        || rawIds.size() > MAX_GALLERY_IMAGES) {
      errors.add(
          new FieldErrorItem(
              "product.gallery_image_ids", "INVALID_SIZE", "상품 갤러리 이미지는 1장 이상 10장 이하로 등록해 주세요."));
      return List.of();
    }

    List<Long> parsed = new ArrayList<>(rawIds.size());
    Set<Long> seen = new LinkedHashSet<>();
    for (int i = 0; i < rawIds.size(); i++) {
      String raw = rawIds.get(i);
      String trimmed = raw == null ? "" : raw.trim();
      if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
        errors.add(
            new FieldErrorItem(
                "product.gallery_image_ids[" + i + "]",
                "INVALID_FORMAT",
                "갤러리 이미지 ID는 양의 정수 문자열이어야 합니다."));
        continue;
      }
      long id;
      try {
        id = Long.parseLong(trimmed);
      } catch (NumberFormatException ex) {
        errors.add(
            new FieldErrorItem(
                "product.gallery_image_ids[" + i + "]", "INVALID_FORMAT", "허용 범위를 벗어난 이미지 ID입니다."));
        continue;
      }
      if (!seen.add(id)) {
        errors.add(
            new FieldErrorItem(
                "product.gallery_image_ids[" + i + "]",
                "DUPLICATE_VALUE",
                "갤러리 이미지 ID는 중복될 수 없습니다."));
        continue;
      }
      parsed.add(id);
    }
    return List.copyOf(parsed);
  }

  private void validateNoticePlaceholders(
      Map<String, Object> noticeValues, List<FieldErrorItem> errors) {
    for (Map.Entry<String, Object> entry : noticeValues.entrySet()) {
      if (entry.getValue() instanceof String text) {
        String compact = text.replaceAll("\\s+", "");
        if (FORBIDDEN_NOTICE_PLACEHOLDERS.contains(compact)) {
          errors.add(
              new FieldErrorItem(
                  "product.notice_values." + entry.getKey(),
                  "INVALID_VALUE",
                  "고시 항목에는 '상세참조' 대신 실제 값을 입력해 주세요."));
        }
      }
    }
  }

  private ValidatedSaleInput validateSale(SaleRegistrationInput input, LocalDateTime nowUtc) {
    List<FieldErrorItem> errors = new ArrayList<>();

    Long unitPrice = input.unitPrice();
    if (unitPrice == null) {
      errors.add(new FieldErrorItem("sale.unit_price", "REQUIRED", "판매 가격은 필수입니다."));
    } else if (unitPrice < MIN_MONEY || unitPrice > MAX_MONEY) {
      errors.add(
          new FieldErrorItem(
              "sale.unit_price", "OUT_OF_RANGE", "판매 가격은 0원 이상 10,000,000원 이하여야 합니다."));
    }

    Integer supplyQuantity = input.supplyQuantity();
    if (supplyQuantity == null) {
      errors.add(new FieldErrorItem("sale.supply_quantity", "REQUIRED", "판매 재고는 필수입니다."));
    } else if (supplyQuantity < MIN_SUPPLY_QUANTITY || supplyQuantity > MAX_SUPPLY_QUANTITY) {
      errors.add(
          new FieldErrorItem(
              "sale.supply_quantity", "OUT_OF_RANGE", "판매 재고는 0개 이상 10,000개 이하여야 합니다."));
    }

    Integer perMemberLimit = input.perMemberLimit();
    if (perMemberLimit == null) {
      errors.add(new FieldErrorItem("sale.per_member_limit", "REQUIRED", "회원당 구매 한도는 필수입니다."));
    } else if (perMemberLimit < MIN_PER_MEMBER_LIMIT || perMemberLimit > MAX_PER_MEMBER_LIMIT) {
      errors.add(
          new FieldErrorItem(
              "sale.per_member_limit", "OUT_OF_RANGE", "회원당 구매 한도는 0개 이상 100개 이하여야 합니다."));
    } else if (supplyQuantity != null && perMemberLimit > supplyQuantity) {
      errors.add(
          new FieldErrorItem(
              "sale.per_member_limit", "EXCEEDS_SUPPLY", "회원당 구매 한도는 전체 판매 재고보다 클 수 없습니다."));
    }

    Long deliveryFee = input.deliveryFee();
    if (deliveryFee == null) {
      errors.add(new FieldErrorItem("sale.delivery_fee", "REQUIRED", "배송비는 필수입니다."));
    } else if (deliveryFee < MIN_MONEY || deliveryFee > MAX_MONEY) {
      errors.add(
          new FieldErrorItem(
              "sale.delivery_fee", "OUT_OF_RANGE", "배송비는 0원 이상 10,000,000원 이하여야 합니다."));
    }

    String dispatchNotice = trimToNull(input.dispatchNotice());
    if (dispatchNotice == null) {
      errors.add(new FieldErrorItem("sale.dispatch_notice", "REQUIRED", "출고 안내는 필수입니다."));
    } else if (codePointLength(dispatchNotice) > MAX_DISPATCH_NOTICE_LENGTH) {
      errors.add(
          new FieldErrorItem(
              "sale.dispatch_notice", "MAX_LENGTH_EXCEEDED", "출고 안내는 1,000자 이하로 입력해 주세요."));
    }

    LocalDateTime startsAt = parseUtcTimestamp(input.startsAt(), "sale.starts_at", errors);
    LocalDateTime endsAt = parseUtcTimestamp(input.endsAt(), "sale.ends_at", errors);

    if (startsAt != null && !startsAt.isAfter(nowUtc)) {
      errors.add(
          new FieldErrorItem("sale.starts_at", "MUST_BE_FUTURE", "판매 시작 시각은 현재 시각 이후여야 합니다."));
    }
    if (startsAt != null && endsAt != null && !startsAt.isBefore(endsAt)) {
      errors.add(
          new FieldErrorItem("sale.ends_at", "INVALID_RANGE", "판매 종료 시각은 판매 시작 시각보다 이후여야 합니다."));
    }

    if (!errors.isEmpty()) {
      throw new ApiException(CommonErrorCode.INVALID_INPUT, "입력값을 확인해 주세요.", errors);
    }

    return new ValidatedSaleInput(
        unitPrice, supplyQuantity, perMemberLimit, startsAt, endsAt, deliveryFee, dispatchNotice);
  }

  private List<StoredFileRecord> verifyAndOrderFiles(
      long sellerId, List<Long> galleryIds, List<Long> descriptionIds) {
    Set<Long> allIds = new LinkedHashSet<>(galleryIds);
    allIds.addAll(descriptionIds);

    List<StoredFileRecord> records;
    try {
      records = fileMapper.findByIds(List.copyOf(allIds));
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "파일 정보를 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    Map<Long, StoredFileRecord> byId = new LinkedHashMap<>();
    for (StoredFileRecord record : records) {
      byId.put(record.id(), record);
    }

    List<StoredFileRecord> orderedGallery = new ArrayList<>(galleryIds.size());
    for (Long fileId : galleryIds) {
      StoredFileRecord file = byId.get(fileId);
      validateOwnedFile(file, sellerId, FilePurpose.PRODUCT_GALLERY);
      orderedGallery.add(file);
    }

    for (Long fileId : descriptionIds) {
      StoredFileRecord file = byId.get(fileId);
      validateOwnedFile(file, sellerId, FilePurpose.PRODUCT_BODY);
    }

    return List.copyOf(orderedGallery);
  }

  private void validateOwnedFile(
      StoredFileRecord file, long sellerId, FilePurpose expectedPurpose) {
    if (file == null || file.ownerId() != sellerId) {
      throw new ApiException(CommonErrorCode.FILE_ACCESS_DENIED, "본인이 업로드한 이미지 파일만 등록할 수 있습니다.");
    }
    if (!expectedPurpose.name().equals(file.purpose())) {
      throw new ApiException(CommonErrorCode.FILE_ACCESS_DENIED, "파일 용도가 일치하지 않아 등록할 수 없습니다.");
    }
    if (!ALLOWED_IMAGE_MIME_TYPES.contains(file.mimeType())
        || file.byteSize() < 1
        || file.byteSize() > MAX_FILE_BYTE_SIZE) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT, "허용된 이미지 형식(JPEG/PNG, 5MiB 이하)만 등록할 수 있습니다.");
    }
  }

  private SellerProfileRecord loadSellerProfile(long sellerId) {
    try {
      return sellerProfileMapper
          .findByMemberId(sellerId)
          .orElseThrow(() ->
              new ApiException(CommonErrorCode.FORBIDDEN, "판매자 프로필이 등록된 계정만 상품을 등록할 수 있습니다."));
    } catch (DataAccessException ex) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE, "판매자 정보를 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }
  }

  private void throwForFailedCheck(ProductCheckAssessmentResponse assessment) {
    boolean externalError =
        assessment.blockingCodes().stream().anyMatch(EXTERNAL_ERROR_BLOCKING_CODES::contains);
    Map<String, Object> context =
        Map.of(
            "blocking_codes", assessment.blockingCodes(),
            "guidance", assessment.guidance());

    if (externalError) {
      throw new ApiException(
          CommonErrorCode.SERVICE_UNAVAILABLE,
          "공식 인증 또는 리콜 조회 서비스에 일시적인 오류가 발생해 등록할 수 없습니다. 잠시 후 다시 시도해 주세요.",
          List.of(),
          ErrorAction.RETRY_LATER,
          context);
    }

    throw new ApiException(
        ProductErrorCode.PRODUCT_CHECK_REJECTED,
        ProductErrorCode.PRODUCT_CHECK_REJECTED.defaultMessage(),
        List.of(),
        ErrorAction.EDIT_INPUT,
        context);
  }

  private List<ProductCheckInsertRow> buildProductCheckRows(
      long productId, ProductCheckAssessmentResponse assessment) {
    List<ProductCheckInsertRow> rows = new ArrayList<>(assessment.checks().size());
    for (Object checkObj : assessment.checks()) {
      if (checkObj instanceof ProductCertificationCheckResponse cert) {
        Map<String, Object> resultData = new LinkedHashMap<>();
        resultData.put("source", cert.source());
        resultData.put("official_records", cert.officialRecords());
        resultData.put("differences", cert.differences());
        rows.add(
            new ProductCheckInsertRow(
                productId,
                cert.checkKind(),
                cert.resultStatus(),
                cert.matchStatus(),
                cert.restrictionFound(),
                serializeJson(resultData),
                parseCheckedAt(cert.checkedAt())));
      } else if (checkObj instanceof ProductRecallCheckResponse recall) {
        Map<String, Object> resultData = new LinkedHashMap<>();
        resultData.put("domestic", recall.domestic());
        resultData.put("foreign", recall.foreign());
        rows.add(
            new ProductCheckInsertRow(
                productId,
                recall.checkKind(),
                recall.resultStatus(),
                recall.matchStatus(),
                recall.restrictionFound(),
                serializeJson(resultData),
                parseCheckedAt(recall.checkedAt())));
      }
    }
    return List.copyOf(rows);
  }

  private LocalDateTime parseCheckedAt(String checkedAt) {
    if (checkedAt == null || checkedAt.isBlank()) {
      return nowUtc();
    }
    try {
      Instant instant = Instant.parse(checkedAt).truncatedTo(ChronoUnit.MICROS);
      return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    } catch (DateTimeParseException ex) {
      return nowUtc();
    }
  }

  private SaleFileImageResponse toSaleFileImageResponse(StoredFileRecord file) {
    LocalDateTime createdAt = file.createdAt() != null ? file.createdAt() : nowUtc();
    return new SaleFileImageResponse(
        String.valueOf(file.id()),
        file.purpose(),
        file.mimeType(),
        file.byteSize(),
        "/api/v1/files/" + file.id() + "/content",
        ServerTime.format(createdAt.toInstant(ZoneOffset.UTC)));
  }

  private LocalDate parseManufacturedDate(String raw, DatePrecision precision) {
    try {
      if (precision == DatePrecision.DAY) {
        return LocalDate.parse(raw);
      }
      if (raw.length() == 7) {
        YearMonth ym = YearMonth.parse(raw);
        return ym.atDay(1);
      }
      LocalDate date = LocalDate.parse(raw);
      return date.getDayOfMonth() == 1 ? date : null;
    } catch (DateTimeParseException ex) {
      return null;
    }
  }

  private String formatManufacturedDate(LocalDate manufacturedOn, DatePrecision precision) {
    if (manufacturedOn == null) {
      return null;
    }
    if (precision == DatePrecision.MONTH) {
      return manufacturedOn.format(YEAR_MONTH_FORMATTER);
    }
    return manufacturedOn.format(DateTimeFormatter.ISO_LOCAL_DATE);
  }

  private LocalDateTime parseUtcTimestamp(String raw, String field, List<FieldErrorItem> errors) {
    String trimmed = trimToNull(raw);
    if (trimmed == null) {
      errors.add(new FieldErrorItem(field, "REQUIRED", "시각 입력은 필수입니다."));
      return null;
    }
    try {
      Instant instant = OffsetDateTime.parse(trimmed).toInstant().truncatedTo(ChronoUnit.MICROS);
      return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    } catch (DateTimeParseException ex) {
      errors.add(new FieldErrorItem(field, "INVALID_FORMAT", "ISO-8601 UTC 시각 형식으로 입력해 주세요."));
      return null;
    }
  }

  private long parsePositiveId(String rawId, String fieldName) {
    String trimmed = rawId == null ? "" : rawId.trim();
    if (!POSITIVE_ID_PATTERN.matcher(trimmed).matches()) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem(fieldName, "INVALID_FORMAT", "양의 정수 ID를 입력해 주세요.")));
    }
    try {
      return Long.parseLong(trimmed);
    } catch (NumberFormatException ex) {
      throw new ApiException(
          CommonErrorCode.INVALID_INPUT,
          "입력값을 확인해 주세요.",
          List.of(new FieldErrorItem(fieldName, "INVALID_FORMAT", "허용 범위를 벗어난 ID입니다.")));
    }
  }

  private Map<String, Object> normalizeJsonMapForValidation(Map<String, Object> raw) {
    if (raw == null || raw.isEmpty()) {
      return Map.of();
    }
    Map<String, Object> normalized = new LinkedHashMap<>();
    for (Map.Entry<String, Object> entry : raw.entrySet()) {
      String key = entry.getKey();
      Object val = entry.getValue();
      if (val instanceof String str) {
        String trimmed = str.trim();
        normalized.put(key, trimmed.isEmpty() ? null : trimmed);
      } else {
        normalized.put(key, val);
      }
    }
    return Collections.unmodifiableMap(normalized);
  }

  private Map<String, Object> stripNullEntries(Map<String, Object> source) {
    if (source == null || source.isEmpty()) {
      return Map.of();
    }
    Map<String, Object> compact = new LinkedHashMap<>();
    for (Map.Entry<String, Object> entry : source.entrySet()) {
      if (entry.getValue() != null) {
        compact.put(entry.getKey(), entry.getValue());
      }
    }
    return Collections.unmodifiableMap(compact);
  }

  private String serializeJson(Object value) {
    try {
      return jsonMapper.writeValueAsString(value);
    } catch (JacksonException ex) {
      throw new ApiException(CommonErrorCode.INTERNAL_ERROR, "데이터 직렬화에 실패했습니다.");
    }
  }

  private LocalDateTime nowUtc() {
    return LocalDateTime.ofInstant(
        Instant.now(clock).truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
  }

  private String formatTimestamp(LocalDateTime utcDateTime) {
    return ServerTime.format(utcDateTime.toInstant(ZoneOffset.UTC));
  }

  private static void putIfNotNull(Map<String, Object> map, String key, Object value) {
    if (value != null) {
      map.put(key, value);
    }
  }

  private static int codePointLength(String value) {
    return value.codePointCount(0, value.length());
  }

  private static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private record ValidatedProductInput(
      long categoryId,
      String name,
      String modelName,
      String derivativeModel,
      String sellerSku,
      String brand,
      String manufacturer,
      LocalDate manufacturedOn,
      DatePrecision manufactureDatePrecision,
      Map<String, Object> attributeValues,
      Map<String, Object> noticeValues,
      String qualityAssurance,
      CertificationType certificationType,
      String certificationNumber,
      CategoryCertificationType certPolicy,
      List<Long> galleryImageIds) {}

  private record ValidatedSaleInput(
      long unitPrice,
      int supplyQuantity,
      int perMemberLimit,
      LocalDateTime startsAt,
      LocalDateTime endsAt,
      long deliveryFee,
      String dispatchNotice) {}
}
