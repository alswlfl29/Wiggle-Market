package com.ssafy.market.sale.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.security.InvalidMemberTokenException;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.meta.domain.CategoryNoticeField;
import com.ssafy.market.meta.domain.FieldValueType;
import com.ssafy.market.meta.mapper.CategoryPolicyMapper;
import com.ssafy.market.order.service.ProductRestrictionChecker;
import com.ssafy.market.sale.domain.MemberSaleUsageRecord;
import com.ssafy.market.sale.domain.ProductCheckRecord;
import com.ssafy.market.sale.domain.ProductGalleryImageRecord;
import com.ssafy.market.sale.domain.PublicSaleDetailRecord;
import com.ssafy.market.sale.mapper.PublicSaleDetailMapper;
import com.ssafy.market.sale.service.PublicSaleDetailService;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = PublicSaleDetailController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  ProductRestrictionChecker.class,
  PublicSaleDetailService.class
})
class PublicSaleDetailControllerMockMvcTest {

  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";
  private static final LocalDateTime PAST = LocalDateTime.of(2020, 1, 1, 0, 0, 0);
  private static final LocalDateTime FUTURE = LocalDateTime.of(2099, 1, 1, 0, 0, 0);
  private static final LocalDateTime T1 = LocalDateTime.of(2026, 12, 14, 1, 0, 0);

  @Autowired private MockMvc mockMvc;

  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;
  @MockitoBean private PublicSaleDetailMapper publicSaleDetailMapper;
  @MockitoBean private CategoryPolicyMapper categoryPolicyMapper;

  @Test
  void getSaleDetailAllowsAnonymousAndOmitsViewerContext() throws Exception {
    stubValidSale();

    mockMvc
        .perform(get("/api/v1/sales/801"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("801"))
        .andExpect(jsonPath("$.data.product_id").value("601"))
        .andExpect(jsonPath("$.data.display_status").value("ON_SALE"))
        .andExpect(jsonPath("$.data.remaining_quantity").value(28))
        .andExpect(jsonPath("$.data.seller.id").value("20"))
        .andExpect(jsonPath("$.data.seller.display_name").value("꼬물 장난감 상점"))
        .andExpect(jsonPath("$.data.seller.legal_name").doesNotExist())
        .andExpect(jsonPath("$.data.representative_image.id").value("501"))
        .andExpect(
            jsonPath("$.data.representative_image.content_url").value("/api/v1/files/501/content"))
        .andExpect(jsonPath("$.data.product.manufactured_date").value("2026-10"))
        .andExpect(jsonPath("$.data.product.description_doc.type").value("doc"))
        .andExpect(jsonPath("$.data.viewer").doesNotExist())
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void getSaleDetailIncludesMemberViewerContextWithNoStoreAndHandlesNonMemberRoles()
      throws Exception {
    stubValidSale();
    when(memberJwtService.verify("member-tok")).thenReturn(10L);
    when(memberRoleMapper.findCurrentRole(10L)).thenReturn(Optional.of("MEMBER"));
    when(publicSaleDetailMapper.findMemberSaleUsage(801L, 10L))
        .thenReturn(Optional.of(new MemberSaleUsageRecord(0, 1)));
    when(publicSaleDetailMapper.findPendingOrderIds(801L, 10L)).thenReturn(List.of());

    mockMvc
        .perform(get("/api/v1/sales/801").cookie(new Cookie("wm_auth", "member-tok")))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.viewer.remaining_limit").value(1))
        .andExpect(jsonPath("$.data.viewer.purchasable_quantity").value(1))
        .andExpect(jsonPath("$.data.viewer.pending_order_ids").isEmpty())
        .andExpect(jsonPath("$.data.viewer.action").value("BUY"))
        .andExpect(jsonPath("$.data.viewer.role").value("MEMBER"));

    when(memberJwtService.verify("seller-tok")).thenReturn(20L);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));

    mockMvc
        .perform(get("/api/v1/sales/801").cookie(new Cookie("wm_auth", "seller-tok")))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.viewer.remaining_limit").value(nullValue()))
        .andExpect(jsonPath("$.data.viewer.purchasable_quantity").value(nullValue()))
        .andExpect(jsonPath("$.data.viewer.pending_order_ids").isEmpty())
        .andExpect(jsonPath("$.data.viewer.action").value("ROLE_NOT_ALLOWED"))
        .andExpect(jsonPath("$.data.viewer.role").value("SELLER"));

    when(memberJwtService.verify("expired-tok")).thenThrow(new InvalidMemberTokenException(true));
    mockMvc
        .perform(get("/api/v1/sales/801").cookie(new Cookie("wm_auth", "expired-tok")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.viewer").doesNotExist());
  }

  @Test
  void getSaleNoticeAndCertificationReturnPublicContractAndErrors() throws Exception {
    stubValidSale();
    when(categoryPolicyMapper.findNoticeFieldsByCategoryId(11L))
        .thenReturn(
            List.of(
                new CategoryNoticeField(
                    1L,
                    11L,
                    "CHILDREN_TOY",
                    "material",
                    "재질",
                    FieldValueType.TEXT,
                    true,
                    "attribute_values.material",
                    "{}",
                    1)));

    mockMvc
        .perform(get("/api/v1/sales/801/notice"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.sale_id").value("801"))
        .andExpect(jsonPath("$.data.notice_group_code").value("CHILDREN_TOY"))
        .andExpect(jsonPath("$.data.fields[0].field_key").value("material"))
        .andExpect(jsonPath("$.data.fields[0].value").value("합성수지"))
        .andExpect(jsonPath("$.data.quality_assurance").value("구매일로부터 1년간 품질보증."));

    mockMvc
        .perform(get("/api/v1/sales/801/certification"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.sale_id").value("801"))
        .andExpect(jsonPath("$.data.seller_input.certification_number").value("CB061R0000-6001"))
        .andExpect(jsonPath("$.data.checks[0].check_kind").value("CERTIFICATION"))
        .andExpect(jsonPath("$.data.checks[1].check_kind").value("RECALL"))
        .andExpect(jsonPath("$.data.checks[1].domestic.result_status").value("EMPTY"))
        .andExpect(jsonPath("$.data.checks[1].foreign.result_status").value("EMPTY"))
        .andExpect(jsonPath("$.data.guidance").isArray());

    mockMvc
        .perform(get("/api/v1/sales/not-a-number/notice"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

    when(publicSaleDetailMapper.findSaleDetailById(999L)).thenReturn(Optional.empty());
    mockMvc
        .perform(get("/api/v1/sales/999/certification"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
  }

  private void stubValidSale() {
    when(publicSaleDetailMapper.findSaleDetailById(801L))
        .thenReturn(
            Optional.of(
                new PublicSaleDetailRecord(
                    801L,
                    601L,
                    20L,
                    11L,
                    "아기 블록 기본 세트",
                    24000L,
                    3000L,
                    30,
                    2,
                    1,
                    1,
                    PAST,
                    FUTURE,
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
                    "{\"material\":\"합성수지\"}",
                    "{\"country_of_origin\":\"대한민국\"}",
                    "구매일로부터 1년간 품질보증.",
                    "{\"type\":\"doc\",\"content\":[]}",
                    "SAFETY_CONFIRMATION",
                    "CB061R0000-6001",
                    false,
                    false,
                    true)));
    when(publicSaleDetailMapper.findProductGalleryImages(601L))
        .thenReturn(
            List.of(
                new ProductGalleryImageRecord(
                    501L, "PRODUCT_GALLERY", "image/jpeg", 184320L, T1, 0)));
    String recallJson =
        """
        {
          "domestic": {
            "result_status": "EMPTY",
            "match_status": "NOT_APPLICABLE",
            "restriction_found": false,
            "checked_at": "2026-12-14T01:00:00.000000Z",
            "official_records": [],
            "differences": []
          },
          "foreign": {
            "result_status": "EMPTY",
            "match_status": "NOT_APPLICABLE",
            "restriction_found": false,
            "checked_at": "2026-12-14T01:00:00.000000Z",
            "official_records": [],
            "differences": []
          }
        }
        """;
    when(publicSaleDetailMapper.findProductChecks(601L))
        .thenReturn(
            List.of(
                new ProductCheckRecord("CERTIFICATION", "SUCCESS", "MATCH", false, null, T1),
                new ProductCheckRecord(
                    "RECALL", "EMPTY", "NOT_APPLICABLE", false, recallJson, T1)));
  }
}
