package com.ssafy.market.sale.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.meta.domain.FieldValueType;
import com.ssafy.market.meta.mapper.CategoryPolicyMapper;
import com.ssafy.market.order.service.ProductRestrictionChecker;
import com.ssafy.market.sale.domain.MemberSaleUsageRecord;
import com.ssafy.market.sale.domain.ProductCheckRecord;
import com.ssafy.market.sale.domain.ProductGalleryImageRecord;
import com.ssafy.market.sale.domain.PublicSaleDetailRecord;
import com.ssafy.market.sale.dto.response.CertificationCheckResponse;
import com.ssafy.market.sale.dto.response.RecallCheckResponse;
import com.ssafy.market.sale.dto.response.SaleCertificationResponse;
import com.ssafy.market.sale.dto.response.SaleDetailResponse;
import com.ssafy.market.sale.dto.response.SaleNoticeResponse;
import com.ssafy.market.sale.mapper.PublicSaleDetailMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PublicSaleDetailServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-14T02:00:00Z");
  private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 14, 0, 0, 0);
  private static final LocalDateTime T1 = LocalDateTime.of(2026, 12, 14, 1, 0, 0);
  private static final LocalDateTime T9 = LocalDateTime.of(2026, 12, 14, 9, 0, 0);

  private PublicSaleDetailMapper saleDetailMapper;
  private CategoryPolicyMapper categoryPolicyMapper;
  private PublicSaleDetailService service;

  @BeforeEach
  void setUp() {
    saleDetailMapper = mock(PublicSaleDetailMapper.class);
    categoryPolicyMapper = mock(CategoryPolicyMapper.class);
    service =
        new PublicSaleDetailService(
            saleDetailMapper,
            categoryPolicyMapper,
            new ProductRestrictionChecker(),
            JsonMapper.builder().build(),
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void guestReceivesPublicSaleDetailWithoutViewerContextOrUsageQueries() {
    when(saleDetailMapper.findSaleDetailById(801L))
        .thenReturn(Optional.of(sampleSale(T0, T9, 30, 1, 1, 2)));
    when(saleDetailMapper.findProductGalleryImages(601L))
        .thenReturn(
            List.of(
                new ProductGalleryImageRecord(
                    501L, "PRODUCT_GALLERY", "image/jpeg", 184320L, T1, 0),
                new ProductGalleryImageRecord(
                    502L, "PRODUCT_GALLERY", "image/png", 91200L, T1, 1)));
    when(saleDetailMapper.findProductChecks(601L)).thenReturn(validChecks());

    SaleDetailResponse response = service.getSaleDetail("801", null);

    assertThat(response.id()).isEqualTo("801");
    assertThat(response.displayStatus()).isEqualTo("ON_SALE");
    assertThat(response.remainingQuantity()).isEqualTo(28);
    assertThat(response.seller().displayName()).isEqualTo("꼬물 장난감 상점");
    assertThat(response.representativeImage().id()).isEqualTo("501");
    assertThat(response.product().galleryImageIds()).containsExactly("501", "502");
    assertThat(response.product().manufacturedDate()).isEqualTo("2026-10");
    assertThat(response.viewer()).isNull();
    verify(saleDetailMapper, never()).findMemberSaleUsage(801L, 0L);
    verify(saleDetailMapper, never()).findPendingOrderIds(801L, 0L);
  }

  @Test
  void memberReceivesPurchaseCapacityAndPrioritizesCheckOrderWhenPendingOrderExists() {
    when(saleDetailMapper.findSaleDetailById(801L))
        .thenReturn(Optional.of(sampleSale(T0, T9, 30, 1, 1, 2)));
    when(saleDetailMapper.findProductGalleryImages(601L)).thenReturn(List.of());
    when(saleDetailMapper.findProductChecks(601L)).thenReturn(validChecks());
    when(saleDetailMapper.findMemberSaleUsage(801L, 10L))
        .thenReturn(Optional.of(new MemberSaleUsageRecord(1, 0)));
    when(saleDetailMapper.findPendingOrderIds(801L, 10L)).thenReturn(List.of(9001L));

    SaleDetailResponse response =
        service.getSaleDetail("801", new AuthenticatedMember(10L, MemberRole.MEMBER));

    assertThat(response.viewer()).isNotNull();
    assertThat(response.viewer().remainingLimit()).isEqualTo(1);
    assertThat(response.viewer().purchasableQuantity()).isEqualTo(1);
    assertThat(response.viewer().pendingOrderIds()).containsExactly("9001");
    assertThat(response.viewer().action()).isEqualTo("CHECK_ORDER");
    assertThat(response.viewer().role()).isEqualTo("MEMBER");
  }

  @Test
  void sellerAndAdminReceiveRoleNotAllowedWithoutPersonalLimitOrOrders() {
    when(saleDetailMapper.findSaleDetailById(801L))
        .thenReturn(Optional.of(sampleSale(T0, T9, 30, 1, 1, 2)));
    when(saleDetailMapper.findProductGalleryImages(601L)).thenReturn(List.of());
    when(saleDetailMapper.findProductChecks(601L)).thenReturn(validChecks());

    SaleDetailResponse sellerView =
        service.getSaleDetail("801", new AuthenticatedMember(20L, MemberRole.SELLER));
    SaleDetailResponse adminView =
        service.getSaleDetail("801", new AuthenticatedMember(1L, MemberRole.ADMIN));

    assertThat(sellerView.viewer().action()).isEqualTo("ROLE_NOT_ALLOWED");
    assertThat(sellerView.viewer().remainingLimit()).isNull();
    assertThat(sellerView.viewer().purchasableQuantity()).isNull();
    assertThat(sellerView.viewer().pendingOrderIds()).isEmpty();
    assertThat(adminView.viewer().action()).isEqualTo("ROLE_NOT_ALLOWED");
    verify(saleDetailMapper, never()).findMemberSaleUsage(801L, 20L);
    verify(saleDetailMapper, never()).findPendingOrderIds(801L, 20L);
  }

  @Test
  void displayStatusFollowsPriorityRestrictedEndedScheduledSoldOutOnSale() {
    when(saleDetailMapper.findProductGalleryImages(601L)).thenReturn(List.of());

    // 1. RESTRICTED beats ENDED (certification ERROR is not offset by recall EMPTY 0건)
    when(saleDetailMapper.findSaleDetailById(801L))
        .thenReturn(Optional.of(sampleSale(T0, T1, 10, 0, 0, 2)));
    when(saleDetailMapper.findProductChecks(601L))
        .thenReturn(
            List.of(
                new ProductCheckRecord("CERTIFICATION", "ERROR", "INDETERMINATE", null, null, T1),
                new ProductCheckRecord("RECALL", "EMPTY", "NOT_APPLICABLE", false, null, T1)));
    assertThat(service.getSaleDetail("801", null).displayStatus()).isEqualTo("RESTRICTED");

    // 2. ENDED beats SOLD_OUT
    when(saleDetailMapper.findSaleDetailById(801L))
        .thenReturn(Optional.of(sampleSale(T0, T1, 10, 5, 5, 2)));
    when(saleDetailMapper.findProductChecks(601L)).thenReturn(validChecks());
    assertThat(service.getSaleDetail("801", null).displayStatus()).isEqualTo("ENDED");

    // 3. SCHEDULED beats SOLD_OUT
    when(saleDetailMapper.findSaleDetailById(801L))
        .thenReturn(
            Optional.of(sampleSale(LocalDateTime.of(2026, 12, 14, 3, 0, 0), T9, 0, 0, 0, 0)));
    assertThat(service.getSaleDetail("801", null).displayStatus()).isEqualTo("SCHEDULED");

    // 4. SOLD_OUT when remaining quantity is 0 during sale window
    when(saleDetailMapper.findSaleDetailById(801L))
        .thenReturn(Optional.of(sampleSale(T0, T9, 10, 4, 6, 2)));
    assertThat(service.getSaleDetail("801", null).displayStatus()).isEqualTo("SOLD_OUT");
  }

  @Test
  void getSaleNoticeComposesBaseAttributesAndNoticeValuesWithoutCertificationFallback() {
    when(saleDetailMapper.findSaleDetailById(801L))
        .thenReturn(Optional.of(sampleSale(T0, T9, 30, 1, 1, 2)));
    when(categoryPolicyMapper.findNoticeFieldsByCategoryId(11L))
        .thenReturn(
            List.of(
                new CategoryNoticeField(
                    1L,
                    11L,
                    "CHILDREN_TOY",
                    "name",
                    "품명",
                    FieldValueType.TEXT,
                    true,
                    "name",
                    "{}",
                    1),
                new CategoryNoticeField(
                    2L,
                    11L,
                    "CHILDREN_TOY",
                    "manufactured_on",
                    "제조년월",
                    FieldValueType.MONTH,
                    false,
                    "manufactured_on",
                    "{}",
                    2),
                new CategoryNoticeField(
                    3L,
                    11L,
                    "CHILDREN_TOY",
                    "material",
                    "재질",
                    FieldValueType.TEXT,
                    true,
                    "attribute_values.material",
                    "{}",
                    3),
                new CategoryNoticeField(
                    4L,
                    11L,
                    "CHILDREN_TOY",
                    "country_of_origin",
                    "제조국",
                    FieldValueType.TEXT,
                    true,
                    null,
                    "{}",
                    4)));

    SaleNoticeResponse response = service.getSaleNotice("801");

    assertThat(response.saleId()).isEqualTo("801");
    assertThat(response.noticeGroupCode()).isEqualTo("CHILDREN_TOY");
    assertThat(response.qualityAssurance()).isEqualTo("구매일로부터 1년간 품질보증. A/S 02-1234-5678");
    assertThat(response.fields())
        .extracting("fieldKey", "value", "sourceField")
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("name", "아기 블록 기본 세트", "name"),
            org.assertj.core.groups.Tuple.tuple("manufactured_on", "2026-10", "manufactured_on"),
            org.assertj.core.groups.Tuple.tuple("material", "합성수지", "attribute_values.material"),
            org.assertj.core.groups.Tuple.tuple(
                "country_of_origin", "대한민국", "notice_values.country_of_origin"));
  }

  @Test
  void getSaleCertificationPreservesStoredChecksWithoutFabricatingMissingRecallScopes() {
    when(saleDetailMapper.findSaleDetailById(801L))
        .thenReturn(Optional.of(sampleSale(T0, T9, 30, 1, 1, 2)));
    String certData =
        """
        {
          "source": {
            "provider": "SAFETY_KOREA",
            "api_id": "SAFETY-01",
            "endpoint": "/openapi/api/cert/certificationDetail.json",
            "display_name": "국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세",
            "external_result_code": "2000",
            "auth_key": "SECRET-MUST-NOT-LEAK"
          },
          "official_records": [
            {"certification_number": "CB061R0000-6001", "certification_status": "VALID"}
          ],
          "differences": []
        }
        """;
    String partialRecallData =
        """
        {
          "domestic": {
            "result_status": "ERROR",
            "match_status": "INDETERMINATE",
            "restriction_found": null,
            "checked_at": "2026-12-14T01:00:00.000000Z",
            "official_records": [],
            "differences": []
          }
        }
        """;
    when(saleDetailMapper.findProductChecks(601L))
        .thenReturn(
            List.of(
                new ProductCheckRecord("CERTIFICATION", "SUCCESS", "MATCH", false, certData, T1),
                new ProductCheckRecord(
                    "RECALL", "ERROR", "INDETERMINATE", null, partialRecallData, T1)));

    SaleCertificationResponse response = service.getSaleCertification("801");

    assertThat(response.saleId()).isEqualTo("801");
    assertThat(response.sellerInput().certificationNumber()).isEqualTo("CB061R0000-6001");
    assertThat(response.checks()).hasSize(2);

    CertificationCheckResponse cert = (CertificationCheckResponse) response.checks().get(0);
    assertThat(cert.resultStatus()).isEqualTo("SUCCESS");
    assertThat(cert.restrictionFound()).isFalse();
    assertThat(cert.source().provider()).isEqualTo("SAFETY_KOREA");
    assertThat(cert.officialRecords()).hasSize(1);

    RecallCheckResponse recall = (RecallCheckResponse) response.checks().get(1);
    assertThat(recall.resultStatus()).isEqualTo("ERROR");
    assertThat(recall.restrictionFound()).isNull();
    assertThat(recall.domestic()).isNotNull();
    assertThat(recall.domestic().resultStatus()).isEqualTo("ERROR");
    assertThat(recall.domestic().restrictionFound()).isNull();
    assertThat(recall.foreign()).isNull();
  }

  @Test
  void invalidOrMissingSaleIdThrowsExpectedApiExceptions() {
    assertThatThrownBy(() -> service.getSaleDetail("abc", null))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.INVALID_INPUT);

    when(saleDetailMapper.findSaleDetailById(999L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.getSaleNotice("999"))
        .isInstanceOf(ApiException.class)
        .extracting(ex -> ((ApiException) ex).errorCode())
        .isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  private PublicSaleDetailRecord sampleSale(
      LocalDateTime startsAt,
      LocalDateTime endsAt,
      int supply,
      int held,
      int sold,
      int perMemberLimit) {
    return new PublicSaleDetailRecord(
        801L,
        601L,
        20L,
        11L,
        "아기 블록 기본 세트",
        24000L,
        3000L,
        supply,
        perMemberLimit,
        held,
        sold,
        startsAt,
        endsAt,
        "결제 완료 후 2영업일 이내 출고합니다.",
        "꼬물 장난감 상점",
        "아이의 즐거운 놀이를 위한 장난감 상점입니다.",
        "0212345678",
        "https://example.com/store/20",
        "아기 블록 기본 세트",
        "BB-001",
        null,
        "BB001",
        "꼬물토이",
        "꼬물완구",
        LocalDate.of(2026, 10, 1),
        "MONTH",
        "{\"material\":\"합성수지\",\"recommended_age\":\"36개월 이상\"}",
        "{\"country_of_origin\":\"대한민국\"}",
        "구매일로부터 1년간 품질보증. A/S 02-1234-5678",
        "{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"유아용 블록 세트입니다.\"}]}]}",
        "SAFETY_CONFIRMATION",
        "CB061R0000-6001",
        false,
        false,
        true);
  }

  private List<ProductCheckRecord> validChecks() {
    return List.of(
        new ProductCheckRecord("CERTIFICATION", "SUCCESS", "MATCH", false, null, T1),
        new ProductCheckRecord("RECALL", "EMPTY", "NOT_APPLICABLE", false, null, T1));
  }
}
