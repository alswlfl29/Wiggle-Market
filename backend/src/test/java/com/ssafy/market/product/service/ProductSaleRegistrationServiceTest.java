package com.ssafy.market.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.auth.domain.SellerProfileRecord;
import com.ssafy.market.auth.mapper.SellerProfileMapper;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.file.domain.StoredFileRecord;
import com.ssafy.market.file.mapper.FileMapper;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.domain.CategoryCertificationType;
import com.ssafy.market.meta.domain.CertificationType;
import com.ssafy.market.meta.domain.DatePrecision;
import com.ssafy.market.meta.domain.FieldValueType;
import com.ssafy.market.meta.domain.ParsedFieldDefinition;
import com.ssafy.market.meta.domain.ValidatedCategoryPolicy;
import com.ssafy.market.meta.service.CategoryPolicyService;
import com.ssafy.market.meta.service.CategoryPolicyValidator;
import com.ssafy.market.product.domain.ProductCheckInsertRow;
import com.ssafy.market.product.domain.ProductEditTarget;
import com.ssafy.market.product.domain.ProductImageInsertRow;
import com.ssafy.market.product.domain.ProductInsertCommand;
import com.ssafy.market.product.domain.SaleEditTarget;
import com.ssafy.market.product.domain.SaleInsertCommand;
import com.ssafy.market.product.dto.request.ProductRegistrationInput;
import com.ssafy.market.product.dto.request.ProductSaleRegisterRequest;
import com.ssafy.market.product.dto.request.ProductSaleReplaceRequest;
import com.ssafy.market.product.dto.request.SaleRegistrationInput;
import com.ssafy.market.product.dto.response.ProductCertificationCheckResponse;
import com.ssafy.market.product.dto.response.ProductCheckAssessmentResponse;
import com.ssafy.market.product.dto.response.ProductCheckInputsResponse;
import com.ssafy.market.product.dto.response.ProductRecallCheckResponse;
import com.ssafy.market.product.dto.response.ProductRecallScopeCheckResponse;
import com.ssafy.market.product.dto.response.SellerSaleRegistrationResponse;
import com.ssafy.market.product.error.ProductErrorCode;
import com.ssafy.market.product.mapper.ProductRegistrationMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ProductSaleRegistrationServiceTest {

  private static final long SELLER_ID = 20L;
  private static final long CATEGORY_ID = 11L;
  private static final Instant BASE_NOW = Instant.parse("2026-12-22T01:00:00.000000Z");

  private final JsonMapper jsonMapper = JsonMapper.builder().build();
  private CategoryPolicyService categoryPolicyService;
  private CategoryPolicyValidator categoryPolicyValidator;
  private TiptapDescriptionValidator tiptapDescriptionValidator;
  private ProductCheckService productCheckService;
  private FileMapper fileMapper;
  private SellerProfileMapper sellerProfileMapper;
  private ProductRegistrationMapper productRegistrationMapper;
  private RecordingTransactionManager transactionManager;
  private AtomicReference<Instant> currentInstant;
  private ProductSaleRegistrationService service;

  @BeforeEach
  void setUp() {
    categoryPolicyService = mock(CategoryPolicyService.class);
    categoryPolicyValidator = new CategoryPolicyValidator(jsonMapper);
    tiptapDescriptionValidator = new TiptapDescriptionValidator(jsonMapper);
    productCheckService = mock(ProductCheckService.class);
    fileMapper = mock(FileMapper.class);
    sellerProfileMapper = mock(SellerProfileMapper.class);
    productRegistrationMapper = mock(ProductRegistrationMapper.class);
    transactionManager = new RecordingTransactionManager();
    currentInstant = new AtomicReference<>(BASE_NOW);
    Clock mutableClock =
        new Clock() {
          @Override
          public ZoneId getZone() {
            return ZoneOffset.UTC;
          }

          @Override
          public Clock withZone(ZoneId zone) {
            return this;
          }

          @Override
          public Instant instant() {
            return currentInstant.get();
          }
        };

    service =
        new ProductSaleRegistrationService(
            categoryPolicyService,
            categoryPolicyValidator,
            tiptapDescriptionValidator,
            productCheckService,
            fileMapper,
            sellerProfileMapper,
            productRegistrationMapper,
            new TransactionTemplate(transactionManager),
            jsonMapper,
            mutableClock);

    when(categoryPolicyService.loadValidatedPolicy(CATEGORY_ID)).thenReturn(toyPolicy());
    when(sellerProfileMapper.findByMemberId(SELLER_ID))
        .thenReturn(Optional.of(sellerProfile(SELLER_ID)));
    when(fileMapper.findByIds(anyList()))
        .thenReturn(
            List.of(
                fileRecord(501L, SELLER_ID, "PRODUCT_GALLERY"),
                fileRecord(502L, SELLER_ID, "PRODUCT_GALLERY"),
                fileRecord(511L, SELLER_ID, "PRODUCT_BODY")));
    when(productCheckService.assessValidated(any(), any(), any(), any(), any(), any(), any()))
        .thenReturn(passingAssessment());

    doAnswer(
            inv -> {
              ProductInsertCommand cmd = inv.getArgument(0);
              cmd.setId(601L);
              return null;
            })
        .when(productRegistrationMapper)
        .insertProduct(any(ProductInsertCommand.class));

    doAnswer(
            inv -> {
              SaleInsertCommand cmd = inv.getArgument(0);
              cmd.setId(801L);
              return null;
            })
        .when(productRegistrationMapper)
        .insertSale(any(SaleInsertCommand.class));
  }

  @Test
  void registersProductSaleImagesAndChecksAtomically() {
    SellerSaleRegistrationResponse response = service.register(SELLER_ID, validRequest());

    assertThat(response.id()).isEqualTo("801");
    assertThat(response.productId()).isEqualTo("601");
    assertThat(response.title()).isEqualTo("아기 블록 기본 세트");
    assertThat(response.displayStatus()).isEqualTo("SCHEDULED");
    assertThat(response.unitPrice()).isEqualTo(24000L);
    assertThat(response.deliveryFee()).isEqualTo(3000L);
    assertThat(response.supplyQuantity()).isEqualTo(30);
    assertThat(response.remainingQuantity()).isEqualTo(30);
    assertThat(response.perMemberLimit()).isEqualTo(2);
    assertThat(response.heldQuantity()).isZero();
    assertThat(response.soldQuantity()).isZero();
    assertThat(response.productVersion()).isEqualTo(1);
    assertThat(response.saleVersion()).isEqualTo(1);
    assertThat(response.canEdit()).isTrue();
    assertThat(response.representativeImage().id()).isEqualTo("501");
    assertThat(response.product().galleryImageIds()).containsExactly("501", "502");
    assertThat(response.product().manufacturedDate()).isEqualTo("2026-10");
    assertThat(transactionManager.commitCount).isEqualTo(1);
    assertThat(transactionManager.rollbackCount).isZero();

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<ProductImageInsertRow>> imgCaptor = ArgumentCaptor.forClass(List.class);
    verify(productRegistrationMapper).insertProductImages(imgCaptor.capture());
    assertThat(imgCaptor.getValue())
        .containsExactly(
            new ProductImageInsertRow(601L, 501L, 0), new ProductImageInsertRow(601L, 502L, 1));

    verify(productRegistrationMapper).insertProductDescriptionImages(eq(601L), eq(List.of(511L)));

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<ProductCheckInsertRow>> checkCaptor = ArgumentCaptor.forClass(List.class);
    verify(productRegistrationMapper).insertProductChecks(checkCaptor.capture());
    assertThat(checkCaptor.getValue()).hasSize(2);
    assertThat(checkCaptor.getValue().get(0).checkKind()).isEqualTo("CERTIFICATION");
    assertThat(checkCaptor.getValue().get(1).checkKind()).isEqualTo("RECALL");
  }

  @Test
  void acceptsBoundaryValuesZeroAndMaximums() {
    ProductSaleRegisterRequest zeroBoundary =
        new ProductSaleRegisterRequest(
            validProductInput(List.of("501")),
            new SaleRegistrationInput(
                0L, 0, 0, "2026-12-22T02:00:00Z", "2026-12-22T03:00:00Z", 0L, "즉시 출고"));
    SellerSaleRegistrationResponse zeroResp = service.register(SELLER_ID, zeroBoundary);
    assertThat(zeroResp.unitPrice()).isZero();
    assertThat(zeroResp.deliveryFee()).isZero();
    assertThat(zeroResp.supplyQuantity()).isZero();
    assertThat(zeroResp.perMemberLimit()).isZero();

    ProductSaleRegisterRequest maxBoundary =
        new ProductSaleRegisterRequest(
            validProductInput(List.of("501")),
            new SaleRegistrationInput(
                10_000_000L,
                10_000,
                100,
                "2026-12-22T02:00:00Z",
                "2026-12-22T03:00:00Z",
                10_000_000L,
                "즉시 출고"));
    SellerSaleRegistrationResponse maxResp = service.register(SELLER_ID, maxBoundary);
    assertThat(maxResp.unitPrice()).isEqualTo(10_000_000L);
    assertThat(maxResp.deliveryFee()).isEqualTo(10_000_000L);
    assertThat(maxResp.supplyQuantity()).isEqualTo(10_000);
    assertThat(maxResp.perMemberLimit()).isEqualTo(100);
  }

  @Test
  void rejectsInvalidSaleBoundsAndScheduleAndGalleryDuplicates() {
    ProductSaleRegisterRequest limitExceedsSupply =
        new ProductSaleRegisterRequest(
            validProductInput(List.of("501")),
            new SaleRegistrationInput(
                1000L, 5, 6, "2026-12-22T02:00:00Z", "2026-12-22T03:00:00Z", 0L, "출고 안내"));
    assertErrorCode(limitExceedsSupply, CommonErrorCode.INVALID_INPUT);

    ProductSaleRegisterRequest pastStart =
        new ProductSaleRegisterRequest(
            validProductInput(List.of("501")),
            new SaleRegistrationInput(
                1000L, 5, 2, "2026-12-22T00:59:59Z", "2026-12-22T03:00:00Z", 0L, "출고 안내"));
    assertErrorCode(pastStart, CommonErrorCode.INVALID_INPUT);

    ProductSaleRegisterRequest endBeforeStart =
        new ProductSaleRegisterRequest(
            validProductInput(List.of("501")),
            new SaleRegistrationInput(
                1000L, 5, 2, "2026-12-22T03:00:00Z", "2026-12-22T03:00:00Z", 0L, "출고 안내"));
    assertErrorCode(endBeforeStart, CommonErrorCode.INVALID_INPUT);

    ProductSaleRegisterRequest duplicateGallery =
        new ProductSaleRegisterRequest(validProductInput(List.of("501", "501")), validSaleInput());
    assertErrorCode(duplicateGallery, CommonErrorCode.INVALID_INPUT);

    ProductSaleRegisterRequest elevenGallery =
        new ProductSaleRegisterRequest(
            validProductInput(List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11")),
            validSaleInput());
    assertErrorCode(elevenGallery, CommonErrorCode.INVALID_INPUT);

    verify(productCheckService, never())
        .assessValidated(any(), any(), any(), any(), any(), any(), any());
    verify(productRegistrationMapper, never()).insertProduct(any());
  }

  @Test
  void rejectsNoticePlaceholderSangseChamjoAndUnsupportedBlankAttributeKey() {
    ProductRegistrationInput badNotice =
        new ProductRegistrationInput(
            "11",
            "아기 블록 기본 세트",
            "BB-001",
            null,
            "BB001",
            "꼬물토이",
            "꼬물완구",
            "2026-10",
            "MONTH",
            Map.of("material", "합성수지"),
            Map.of("country_of_origin", "상세 참조"),
            "구매일로부터 1년",
            validDescriptionDoc(),
            "SAFETY_CONFIRMATION",
            "CB061R0000-6001",
            List.of("501"));

    assertErrorCode(
        new ProductSaleRegisterRequest(badNotice, validSaleInput()), CommonErrorCode.INVALID_INPUT);

    ProductRegistrationInput blankUnknownKey =
        new ProductRegistrationInput(
            "11",
            "아기 블록 기본 세트",
            "BB-001",
            null,
            "BB001",
            "꼬물토이",
            "꼬물완구",
            "2026-10",
            "MONTH",
            Map.of("material", "합성수지", "model_name", "   "),
            Map.of("country_of_origin", "대한민국"),
            "구매일로부터 1년",
            validDescriptionDoc(),
            "SAFETY_CONFIRMATION",
            "CB061R0000-6001",
            List.of("501"));

    assertErrorCode(
        new ProductSaleRegisterRequest(blankUnknownKey, validSaleInput()),
        CommonErrorCode.INVALID_INPUT);
    verify(productRegistrationMapper, never()).insertProduct(any());
  }

  @Test
  void rejectsFileOwnershipAndPurposeViolationsWith403() {
    when(fileMapper.findByIds(anyList()))
        .thenReturn(
            List.of(
                fileRecord(501L, 999L, "PRODUCT_GALLERY"),
                fileRecord(502L, SELLER_ID, "PRODUCT_GALLERY"),
                fileRecord(511L, SELLER_ID, "PRODUCT_BODY")));
    assertErrorCode(validRequest(), CommonErrorCode.FILE_ACCESS_DENIED);

    when(fileMapper.findByIds(anyList()))
        .thenReturn(
            List.of(
                fileRecord(501L, SELLER_ID, "PRODUCT_BODY"),
                fileRecord(502L, SELLER_ID, "PRODUCT_GALLERY"),
                fileRecord(511L, SELLER_ID, "PRODUCT_BODY")));
    assertErrorCode(validRequest(), CommonErrorCode.FILE_ACCESS_DENIED);

    when(fileMapper.findByIds(anyList()))
        .thenReturn(
            List.of(
                fileRecord(501L, SELLER_ID, "PRODUCT_GALLERY"),
                fileRecord(502L, SELLER_ID, "PRODUCT_GALLERY"),
                fileRecord(511L, SELLER_ID, "PRODUCT_GALLERY")));
    assertErrorCode(validRequest(), CommonErrorCode.FILE_ACCESS_DENIED);

    verify(productCheckService, never())
        .assessValidated(any(), any(), any(), any(), any(), any(), any());
    verify(productRegistrationMapper, never()).insertProduct(any());
  }

  @Test
  void rejectsFailedFinalCheckAndExternalLookupErrorWithoutPartialWrites() {
    when(productCheckService.assessValidated(any(), any(), any(), any(), any(), any(), any()))
        .thenReturn(
            new ProductCheckAssessmentResponse(
                null, List.of(), false, List.of("RECALL_RESTRICTED"), List.of("리콜 제한 대상 상품입니다.")));
    assertErrorCode(validRequest(), ProductErrorCode.PRODUCT_CHECK_REJECTED);

    when(productCheckService.assessValidated(any(), any(), any(), any(), any(), any(), any()))
        .thenReturn(
            new ProductCheckAssessmentResponse(
                null,
                List.of(),
                false,
                List.of("CERTIFICATION_LOOKUP_ERROR"),
                List.of("외부 인증 조회 오류")));
    assertErrorCode(validRequest(), CommonErrorCode.SERVICE_UNAVAILABLE);

    verify(productRegistrationMapper, never()).insertProduct(any());
    verify(productRegistrationMapper, never()).insertSale(any());
  }

  @Test
  void rejectsWhenStartsAtElapsesDuringExternalCheck() {
    when(productCheckService.assessValidated(any(), any(), any(), any(), any(), any(), any()))
        .thenAnswer(inv -> {
          // Simulate external Safety Korea check taking long enough that starts_at has passed.
          currentInstant.set(Instant.parse("2026-12-22T02:00:01.000000Z"));
          return passingAssessment();
        });

    assertThatThrownBy(() -> service.register(SELLER_ID, validRequest()))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> {
          ApiException apiEx = (ApiException) ex;
          assertThat(apiEx.errorCode()).isEqualTo(ProductErrorCode.PRODUCT_CHECK_REJECTED);
          assertThat(apiEx.fields()).anyMatch(f -> "STARTS_AT_ELAPSED".equals(f.code()));
        });

    verify(productRegistrationMapper, never()).insertProduct(any());
    verify(productRegistrationMapper, never()).insertSale(any());
    assertThat(transactionManager.rollbackCount).isEqualTo(1);
    assertThat(transactionManager.commitCount).isZero();
  }

  @Test
  void rollsBackTransactionWhenSaleInsertFailsSoNoPartialProductRemains() {
    doThrow(new DataIntegrityViolationException("simulated failure"))
        .when(productRegistrationMapper)
        .insertSale(any(SaleInsertCommand.class));

    assertThatThrownBy(() -> service.register(SELLER_ID, validRequest()))
        .isInstanceOf(DataIntegrityViolationException.class);

    assertThat(transactionManager.rollbackCount).isEqualTo(1);
    assertThat(transactionManager.commitCount).isZero();
  }

  private void assertErrorCode(ProductSaleRegisterRequest request, Object expectedErrorCode) {
    assertThatThrownBy(() -> service.register(SELLER_ID, request))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).errorCode()).isEqualTo(expectedErrorCode));
  }

  @Test
  void replacesBothVersionsAndAllRelatedRowsAfterFreshCheckOutsideTransaction() {
    editableTargets();
    when(productCheckService.assessValidated(any(), any(), any(), any(), any(), any(), any()))
        .thenAnswer(inv -> {
          assertThat(transactionManager.beginCount).isZero();
          assertThat(inv.<String>getArgument(2)).isEqualTo(validRequest().product().name());
          return passingAssessment();
        });
    SellerSaleRegistrationResponse response = service.replace(SELLER_ID, "801", replacement());
    assertThat(response.id()).isEqualTo("801");
    assertThat(response.productId()).isEqualTo("601");
    assertThat(response.productVersion()).isEqualTo(4);
    assertThat(response.saleVersion()).isEqualTo(6);
    assertThat(response.createdAt()).isEqualTo("2026-12-21T00:00:00.000000Z");
    assertThat(response.updatedAt()).isEqualTo("2026-12-22T01:00:00.000000Z");
    assertThat(response.canEdit()).isTrue();
    assertThat(response.displayStatus()).isEqualTo("SCHEDULED");
    ArgumentCaptor<ProductInsertCommand> product =
        ArgumentCaptor.forClass(ProductInsertCommand.class);
    ArgumentCaptor<SaleInsertCommand> sale = ArgumentCaptor.forClass(SaleInsertCommand.class);
    InOrder ordered = inOrder(productRegistrationMapper);
    ordered.verify(productRegistrationMapper).findProductForEdit(601L, true);
    ordered.verify(productRegistrationMapper).findSaleForEdit(801L, true);
    ordered.verify(productRegistrationMapper).findOrderForEdit(801L, true);
    ordered.verify(productRegistrationMapper).updateProduct(product.capture(), eq(3), any());
    ordered.verify(productRegistrationMapper).updateSale(sale.capture(), eq(5), any());
    assertThat(product.getValue().getId()).isEqualTo(601L);
    assertThat(sale.getValue().getId()).isEqualTo(801L);
    assertThat(sale.getValue().getTitle()).isEqualTo(product.getValue().getName());
    assertThat(sale.getValue().getCategoryId()).isEqualTo(product.getValue().getCategoryId());
    verify(productRegistrationMapper).deleteProductImages(601L);
    verify(productRegistrationMapper).deleteProductDescriptionImages(601L);
    verify(productRegistrationMapper).deleteProductChecks(601L);
    ArgumentCaptor<List<ProductCheckInsertRow>> checks = ArgumentCaptor.forClass(List.class);
    verify(productRegistrationMapper).insertProductChecks(checks.capture());
    assertThat(checks.getValue())
        .hasSize(2)
        .allSatisfy(row -> assertThat(row.productId()).isEqualTo(601L));
    assertThat(transactionManager.commitCount).isEqualTo(1);
    verify(productRegistrationMapper, never()).insertProduct(any());
    verify(productRegistrationMapper, never()).insertSale(any());
  }

  @ParameterizedTest
  @CsvSource({"2,5", "3,4", "2,4"})
  void refusesEitherStaleVersionBeforeExternalCheck(int productVersion, int saleVersion) {
    editableTargets();
    ProductSaleReplaceRequest input =
        new ProductSaleReplaceRequest(
            validRequest().product(), validRequest().sale(), productVersion, saleVersion);
    assertReplaceError(input, CommonErrorCode.VERSION_CONFLICT);
    verify(productCheckService, never())
        .assessValidated(any(), any(), any(), any(), any(), any(), any());
    assertNoReplacementWrites();
  }

  @ParameterizedTest
  @CsvSource({"4,5", "3,6", "4,6"})
  void refusesOtherTabCommitDuringInspection(int productVersion, int saleVersion) {
    editableTargets();
    when(productRegistrationMapper.findProductForEdit(601L, true))
        .thenReturn(Optional.of(new ProductEditTarget(601L, SELLER_ID, productVersion)));
    when(productRegistrationMapper.findSaleForEdit(801L, true))
        .thenReturn(Optional.of(editableSale(saleVersion, 0, 0)));
    assertReplaceError(replacement(), CommonErrorCode.VERSION_CONFLICT);
    assertNoReplacementWrites();
    assertThat(transactionManager.rollbackCount).isEqualTo(1);
  }

  @Test
  void refusesExistingStartedSaleEvenWhenSubmittedStartIsInFuture() {
    editableTargets();
    SaleEditTarget started =
        new SaleEditTarget(
            801,
            601,
            SELLER_ID,
            5,
            LocalDateTime.of(2026, 12, 22, 1, 0),
            LocalDateTime.of(2026, 12, 21, 0, 0),
            0,
            0);
    when(productRegistrationMapper.findSaleForEdit(801L, false)).thenReturn(Optional.of(started));
    assertReplaceError(replacement(), ProductErrorCode.SALE_NOT_EDITABLE);
    verify(productCheckService, never())
        .assessValidated(any(), any(), any(), any(), any(), any(), any());
    assertNoReplacementWrites();
  }

  @Test
  void refusesExistingStartElapsedDuringInspectionEvenIfNewStartIsLater() {
    editableTargets();
    when(productCheckService.assessValidated(any(), any(), any(), any(), any(), any(), any()))
        .thenAnswer(inv -> {
          currentInstant.set(Instant.parse("2026-12-22T01:30:00Z"));
          return passingAssessment();
        });
    assertReplaceError(replacement(), ProductErrorCode.SALE_NOT_EDITABLE);
    assertNoReplacementWrites();
    assertThat(transactionManager.rollbackCount).isEqualTo(1);
  }

  @Test
  void rechecksExistingStartAfterWaitingForSaleLock() {
    editableTargets();
    when(productRegistrationMapper.findSaleForEdit(801L, true))
        .thenAnswer(inv -> {
          currentInstant.set(Instant.parse("2026-12-22T01:30:00Z"));
          return Optional.of(editableSale(5, 0, 0));
        });
    assertReplaceError(replacement(), ProductErrorCode.SALE_NOT_EDITABLE);
    assertNoReplacementWrites();
  }

  @Test
  void refusesNewStartElapsedDuringInspectionWhileOldStartIsStillFuture() {
    editableTargets();
    ProductSaleReplaceRequest request =
        new ProductSaleReplaceRequest(
            validRequest().product(),
            new SaleRegistrationInput(
                24000L, 30, 2, "2026-12-22T01:10:00Z", "2026-12-22T09:00:00Z", 3000L, "출고 안내"),
            3,
            5);
    when(productCheckService.assessValidated(any(), any(), any(), any(), any(), any(), any()))
        .thenAnswer(inv -> {
          currentInstant.set(Instant.parse("2026-12-22T01:10:00Z"));
          return passingAssessment();
        });
    assertReplaceError(request, CommonErrorCode.INVALID_INPUT);
    assertNoReplacementWrites();
  }

  @Test
  void refusesOrderCreatedDuringInspectionUsingCurrentLockingRead() {
    editableTargets();
    when(productRegistrationMapper.findOrderForEdit(801L, true)).thenReturn(Optional.of(901L));
    assertReplaceError(replacement(), ProductErrorCode.SALE_NOT_EDITABLE);
    assertNoReplacementWrites();
  }

  @Test
  void refusesEvenCancelledOrExpiredExistingOrderRegardlessOfAggregates() {
    editableTargets();
    when(productRegistrationMapper.findOrderForEdit(801L, false)).thenReturn(Optional.of(901L));
    assertReplaceError(replacement(), ProductErrorCode.SALE_NOT_EDITABLE);
    verify(productCheckService, never())
        .assessValidated(any(), any(), any(), any(), any(), any(), any());
    assertNoReplacementWrites();
  }

  @ParameterizedTest
  @CsvSource({"1,0", "0,1"})
  void refusesAllocatedInventory(int held, int sold) {
    editableTargets();
    when(productRegistrationMapper.findSaleForEdit(801L, true))
        .thenReturn(Optional.of(editableSale(5, held, sold)));
    assertReplaceError(replacement(), ProductErrorCode.SALE_NOT_EDITABLE);
    assertNoReplacementWrites();
  }

  @Test
  void refusesNonOwnerWithoutExternalCallsOrWrites() {
    editableTargets();
    assertThatThrownBy(() -> service.replace(99L, "801", replacement()))
        .isInstanceOfSatisfying(
            ApiException.class,
            ex -> assertThat(ex.errorCode()).isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));
    verify(productCheckService, never())
        .assessValidated(any(), any(), any(), any(), any(), any(), any());
    assertNoReplacementWrites();
  }

  @Test
  void refusesMissingSaleAndInvalidPath() {
    assertThatThrownBy(() -> service.replace(SELLER_ID, "801", replacement()))
        .isInstanceOfSatisfying(
            ApiException.class,
            ex -> assertThat(ex.errorCode()).isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));
    assertThatThrownBy(() -> service.replace(SELLER_ID, "0", replacement()))
        .isInstanceOfSatisfying(
            ApiException.class,
            ex -> assertThat(ex.errorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
    assertNoReplacementWrites();
  }

  @Test
  void requiresFullInputAndBothPositiveVersions() {
    for (ProductSaleReplaceRequest request :
        List.of(
            new ProductSaleReplaceRequest(null, validRequest().sale(), 3, 5),
            new ProductSaleReplaceRequest(validRequest().product(), null, 3, 5),
            new ProductSaleReplaceRequest(validRequest().product(), validRequest().sale(), null, 5),
            new ProductSaleReplaceRequest(validRequest().product(), validRequest().sale(), 3, null),
            new ProductSaleReplaceRequest(validRequest().product(), validRequest().sale(), 0, 5),
            new ProductSaleReplaceRequest(
                validRequest().product(), validRequest().sale(), 3, -1))) {
      assertReplaceError(request, CommonErrorCode.INVALID_INPUT);
    }
    assertReplaceError(null, CommonErrorCode.INVALID_INPUT);
    assertNoReplacementWrites();
  }

  @Test
  void refusesCategoryPolicyChangedDuringInspection() {
    editableTargets();
    ValidatedCategoryPolicy original = toyPolicy();
    ValidatedCategoryPolicy changed =
        new ValidatedCategoryPolicy(
            original.category(),
            original.productFields(),
            original.noticeGroupCode(),
            original.noticeFields(),
            original.certificationTypes(),
            false,
            List.of("changed"));
    when(categoryPolicyService.loadValidatedPolicy(CATEGORY_ID)).thenReturn(original, changed);
    assertReplaceError(replacement(), CommonErrorCode.VERSION_CONFLICT);
    assertNoReplacementWrites();
  }

  @Test
  void rechecksFilesAfterExternalInspection() {
    editableTargets();
    when(fileMapper.findByIds(anyList()))
        .thenReturn(
            List.of(
                fileRecord(501L, SELLER_ID, "PRODUCT_GALLERY"),
                fileRecord(502L, SELLER_ID, "PRODUCT_GALLERY"),
                fileRecord(511L, SELLER_ID, "PRODUCT_BODY")),
            List.of());
    assertReplaceError(replacement(), CommonErrorCode.FILE_ACCESS_DENIED);
    assertNoReplacementWrites();
  }

  @Test
  void refusesFreshFailedCheckInsteadOfTrustingPreviouslyPassedChecks() {
    editableTargets();
    ProductCheckAssessmentResponse passed = passingAssessment();
    when(productCheckService.assessValidated(any(), any(), any(), any(), any(), any(), any()))
        .thenReturn(
            new ProductCheckAssessmentResponse(
                passed.inputs(), passed.checks(), false, List.of("RECALL_FOUND"), List.of()));
    assertReplaceError(replacement(), ProductErrorCode.PRODUCT_CHECK_REJECTED);
    assertNoReplacementWrites();
    assertThat(transactionManager.beginCount).isZero();
  }

  @Test
  void rollsBackWhenSaleVersionConditionalUpdateFailsAfterProductUpdate() {
    editableTargets();
    when(productRegistrationMapper.updateSale(any(), eq(5), any())).thenReturn(0);
    assertReplaceError(replacement(), CommonErrorCode.VERSION_CONFLICT);
    assertThat(transactionManager.rollbackCount).isEqualTo(1);
    assertThat(transactionManager.commitCount).isZero();
    verify(productRegistrationMapper, never()).deleteProductImages(601L);
  }

  @Test
  void rollsBackAllChangesWhenRelatedImageInsertFails() {
    editableTargets();
    doThrow(new DataIntegrityViolationException("simulated failure"))
        .when(productRegistrationMapper)
        .insertProductImages(anyList());
    assertThatThrownBy(() -> service.replace(SELLER_ID, "801", replacement()))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(transactionManager.rollbackCount).isEqualTo(1);
    assertThat(transactionManager.commitCount).isZero();
  }

  private void editableTargets() {
    when(productRegistrationMapper.findSaleForEdit(801L, false))
        .thenReturn(Optional.of(editableSale(5, 0, 0)));
    when(productRegistrationMapper.findSaleForEdit(801L, true))
        .thenReturn(Optional.of(editableSale(5, 0, 0)));
    when(productRegistrationMapper.findProductForEdit(601L, false))
        .thenReturn(Optional.of(new ProductEditTarget(601, SELLER_ID, 3)));
    when(productRegistrationMapper.findProductForEdit(601L, true))
        .thenReturn(Optional.of(new ProductEditTarget(601, SELLER_ID, 3)));
    when(productRegistrationMapper.updateProduct(any(), eq(3), any())).thenReturn(1);
    when(productRegistrationMapper.updateSale(any(), eq(5), any())).thenReturn(1);
  }

  private SaleEditTarget editableSale(int version, int held, int sold) {
    return new SaleEditTarget(
        801,
        601,
        SELLER_ID,
        version,
        LocalDateTime.of(2026, 12, 22, 1, 30),
        LocalDateTime.of(2026, 12, 21, 0, 0),
        held,
        sold);
  }

  private ProductSaleReplaceRequest replacement() {
    return new ProductSaleReplaceRequest(validRequest().product(), validRequest().sale(), 3, 5);
  }

  private void assertReplaceError(
      ProductSaleReplaceRequest request, com.ssafy.market.common.error.ErrorCode expected) {
    assertThatThrownBy(() -> service.replace(SELLER_ID, "801", request))
        .isInstanceOfSatisfying(
            ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(expected));
  }

  private void assertNoReplacementWrites() {
    verify(productRegistrationMapper, never())
        .updateProduct(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    verify(productRegistrationMapper, never())
        .updateSale(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    verify(productRegistrationMapper, never()).deleteProductImages(601L);
    verify(productRegistrationMapper, never()).deleteProductChecks(601L);
  }

  private ProductSaleRegisterRequest validRequest() {
    return new ProductSaleRegisterRequest(
        validProductInput(List.of("501", "502")), validSaleInput());
  }

  private ProductRegistrationInput validProductInput(List<String> galleryIds) {
    return new ProductRegistrationInput(
        "11",
        "아기 블록 기본 세트",
        "BB-001",
        null,
        "BB001",
        "꼬물토이",
        "꼬물완구",
        "2026-10",
        "MONTH",
        Map.of("material", "합성수지"),
        Map.of("country_of_origin", "대한민국"),
        "구매일로부터 1년간 품질보증",
        validDescriptionDoc(),
        "SAFETY_CONFIRMATION",
        "CB061R0000-6001",
        galleryIds);
  }

  private SaleRegistrationInput validSaleInput() {
    return new SaleRegistrationInput(
        24000L,
        30,
        2,
        "2026-12-22T02:00:00Z",
        "2026-12-22T09:00:00Z",
        3000L,
        "결제 완료 후 2영업일 이내 출고합니다.");
  }

  private JsonNode validDescriptionDoc() {
    return jsonMapper.readTree(
        """
        {
          "type": "doc",
          "content": [
            { "type": "paragraph", "content": [{ "type": "text", "text": "안전한 아기 블록" }] },
            { "type": "image", "attrs": { "file_id": "511" } }
          ]
        }
        """);
  }

  private ValidatedCategoryPolicy toyPolicy() {
    Category category = new Category(CATEGORY_ID, 1L, "TOY_BLOCK", "블록 완구", 1);
    List<ParsedFieldDefinition> productFields =
        List.of(
            new ParsedFieldDefinition(
                "name",
                "상품명",
                FieldValueType.TEXT,
                true,
                "name",
                Map.of(),
                100,
                null,
                null,
                List.of(),
                null,
                1),
            new ParsedFieldDefinition(
                "model_name",
                "모델명",
                FieldValueType.TEXT,
                true,
                "model_name",
                Map.of(),
                200,
                null,
                null,
                List.of(),
                null,
                2),
            new ParsedFieldDefinition(
                "manufactured_on",
                "제조년월",
                FieldValueType.MONTH,
                false,
                "manufactured_on",
                Map.of("date_precision", "MONTH"),
                null,
                null,
                null,
                List.of(),
                DatePrecision.MONTH,
                3),
            new ParsedFieldDefinition(
                "material",
                "재질",
                FieldValueType.TEXT,
                true,
                null,
                Map.of("max_length", 100),
                100,
                null,
                null,
                List.of(),
                null,
                4));
    List<ParsedFieldDefinition> noticeFields =
        List.of(
            new ParsedFieldDefinition(
                "country_of_origin",
                "제조국",
                FieldValueType.TEXT,
                true,
                null,
                Map.of("max_length", 100),
                100,
                null,
                null,
                List.of(),
                null,
                1));
    List<CategoryCertificationType> certTypes =
        List.of(
            new CategoryCertificationType(
                CATEGORY_ID,
                CertificationType.SAFETY_CONFIRMATION,
                true,
                true,
                false,
                false,
                true,
                "안전확인 대상입니다."));
    return new ValidatedCategoryPolicy(
        category, productFields, "KIDS_TOY", noticeFields, certTypes, true, List.of());
  }

  private SellerProfileRecord sellerProfile(long sellerId) {
    LocalDateTime ts = LocalDateTime.of(2026, 12, 1, 0, 0);
    return new SellerProfileRecord(
        sellerId,
        "김판매",
        null,
        "06234",
        "enc-road",
        "enc-detail",
        "꼬물 장난감 상점",
        "https://example.com/store/20",
        "아이의 즐거운 놀이를 위한 상점입니다.",
        "0212345678",
        ts,
        ts);
  }

  private StoredFileRecord fileRecord(long id, long ownerId, String purpose) {
    return new StoredFileRecord(
        id,
        ownerId,
        purpose,
        "2026/12/22/" + id + ".jpg",
        "image/jpeg",
        184320L,
        LocalDateTime.of(2026, 12, 22, 0, 30));
  }

  private ProductCheckAssessmentResponse passingAssessment() {
    String ts = "2026-12-22T01:00:00.000000Z";
    ProductCertificationCheckResponse cert =
        new ProductCertificationCheckResponse(
            "CERTIFICATION", "SUCCESS", "MATCH", ts, false, null, List.of(), List.of());
    ProductRecallCheckResponse recall =
        new ProductRecallCheckResponse(
            "RECALL",
            "EMPTY",
            "NOT_APPLICABLE",
            ts,
            false,
            new ProductRecallScopeCheckResponse<>(
                "EMPTY", "NOT_APPLICABLE", false, ts, null, List.of(), List.of()),
            new ProductRecallScopeCheckResponse<>(
                "EMPTY", "NOT_APPLICABLE", false, ts, null, List.of(), List.of()));
    return new ProductCheckAssessmentResponse(
        new ProductCheckInputsResponse(
            "11", "아기 블록 기본 세트", "BB-001", null, "꼬물완구", "SAFETY_CONFIRMATION", "CB061R0000-6001"),
        List.of(cert, recall),
        true,
        List.of(),
        List.of("등록 가능한 검사 결과입니다."));
  }

  private static final class RecordingTransactionManager implements PlatformTransactionManager {
    int beginCount = 0;
    int commitCount = 0;
    int rollbackCount = 0;

    @Override
    public TransactionStatus getTransaction(TransactionDefinition definition) {
      beginCount++;
      return new SimpleTransactionStatus();
    }

    @Override
    public void commit(TransactionStatus status) {
      commitCount++;
    }

    @Override
    public void rollback(TransactionStatus status) {
      rollbackCount++;
    }
  }
}
