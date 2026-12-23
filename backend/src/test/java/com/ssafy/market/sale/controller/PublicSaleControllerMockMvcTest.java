package com.ssafy.market.sale.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.meta.service.CategoryService;
import com.ssafy.market.sale.domain.SaleDisplayStatus;
import com.ssafy.market.sale.domain.SaleListQuery;
import com.ssafy.market.sale.domain.SaleSort;
import com.ssafy.market.sale.domain.SaleSummaryRow;
import com.ssafy.market.sale.mapper.PublicSaleMapper;
import com.ssafy.market.sale.service.PublicSaleQueryService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = PublicSaleController.class)
@Import({
  WebCommonConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  PiiViewMapper.class,
  PublicSaleQueryService.class
})
class PublicSaleControllerMockMvcTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private PublicSaleMapper publicSaleMapper;
  @MockitoBean private CategoryService categoryService;
  @MockitoBean private PiiCipher piiCipher;
  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;

  @Test
  void returnsFilteredSortedPaginatedSalesWithHasNextAndCategoryChildren() throws Exception {
    when(categoryService.findCategoryIdsIncludingChildren(1L)).thenReturn(List.of(1L, 11L, 12L));
    LocalDateTime pastStart = LocalDateTime.of(2020, 1, 1, 0, 0);
    LocalDateTime futureEnd = LocalDateTime.of(2099, 12, 31, 0, 0);
    SaleSummaryRow row1 =
        new SaleSummaryRow(
            801L,
            601L,
            "아기 블록 세트",
            11L,
            20L,
            "꼬물 상점",
            "안전한 유아 완구",
            "0212345678",
            "https://example.com/store/20",
            501L,
            "PRODUCT_GALLERY",
            "image/jpeg",
            184320L,
            LocalDateTime.of(2026, 12, 14, 1, 0),
            24000L,
            3000L,
            pastStart,
            futureEnd,
            30,
            1,
            1,
            false);
    SaleSummaryRow row2 =
        new SaleSummaryRow(
            802L,
            602L,
            "아기 블록 2",
            12L,
            20L,
            "꼬물 상점",
            "안전한 유아 완구",
            "0212345678",
            null,
            null,
            null,
            null,
            null,
            null,
            25000L,
            0L,
            pastStart,
            futureEnd,
            10,
            10,
            0,
            false);
    when(publicSaleMapper.findPublicSales(any())).thenReturn(List.of(row1, row2));

    mockMvc
        .perform(
            get("/api/v1/sales")
                .param("q", "블록")
                .param("category_id", "1")
                .param("display_status", "ON_SALE")
                .param("min_price", "10000")
                .param("max_price", "50000")
                .param("sort", "STARTS_DESC")
                .param("page", "1")
                .param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].id").value("801"))
        .andExpect(jsonPath("$.data.items[0].product_id").value("601"))
        .andExpect(jsonPath("$.data.items[0].category_id").value("11"))
        .andExpect(jsonPath("$.data.items[0].seller.display_name").value("꼬물 상점"))
        .andExpect(
            jsonPath("$.data.items[0].representative_image.content_url")
                .value("/api/v1/files/501/content"))
        .andExpect(jsonPath("$.data.items[0].display_status").value("ON_SALE"))
        .andExpect(jsonPath("$.data.items[0].remaining_quantity").value(28))
        .andExpect(jsonPath("$.data.page").value(1))
        .andExpect(jsonPath("$.data.size").value(1))
        .andExpect(jsonPath("$.data.has_next").value(true))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty());

    ArgumentCaptor<SaleListQuery> captor = ArgumentCaptor.forClass(SaleListQuery.class);
    verify(publicSaleMapper).findPublicSales(captor.capture());
    SaleListQuery query = captor.getValue();
    assertThat(query.keywordLike()).isEqualTo("%블록%");
    assertThat(query.categoryIds()).containsExactly(1L, 11L, 12L);
    assertThat(query.displayStatus()).isEqualTo(SaleDisplayStatus.ON_SALE);
    assertThat(query.minPrice()).isEqualTo(10000L);
    assertThat(query.maxPrice()).isEqualTo(50000L);
    assertThat(query.sort()).isEqualTo(SaleSort.STARTS_DESC);
    assertThat(query.limitPlusOne()).isEqualTo(2);
    assertThat(query.offset()).isZero();
  }

  @Test
  void rejectsRegionFilterInvalidSortInvalidStatusAndInvalidPriceRange() throws Exception {
    mockMvc
        .perform(get("/api/v1/sales").param("region_id", "1101"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("region_id"));

    mockMvc
        .perform(get("/api/v1/sales").param("region", "역삼동"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("region"));

    mockMvc
        .perform(get("/api/v1/sales").param("sort", "LATEST"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("sort"));

    mockMvc
        .perform(get("/api/v1/sales").param("display_status", "Soon"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("display_status"));

    mockMvc
        .perform(get("/api/v1/sales").param("min_price", "50000").param("max_price", "10000"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

    mockMvc
        .perform(get("/api/v1/sales").param("page", "0").param("size", "101"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

    verifyNoInteractions(publicSaleMapper);
  }

  @Test
  void acceptsDefaultSortForStatusPriorityOrdering() throws Exception {
    when(publicSaleMapper.findPublicSales(any())).thenReturn(List.of());

    mockMvc
        .perform(get("/api/v1/sales").param("sort", "DEFAULT"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items").isEmpty());

    ArgumentCaptor<SaleListQuery> captor = ArgumentCaptor.forClass(SaleListQuery.class);
    verify(publicSaleMapper).findPublicSales(captor.capture());
    assertThat(captor.getValue().sort()).isEqualTo(SaleSort.DEFAULT);
  }

  @Test
  void restrictedDisplayStatusReturnsEmptyPageWithoutQueryingMapper() throws Exception {
    mockMvc
        .perform(get("/api/v1/sales").param("display_status", "RESTRICTED"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items").isEmpty())
        .andExpect(jsonPath("$.data.has_next").value(false));
    verifyNoInteractions(publicSaleMapper);
  }

  @Test
  void unknownCategoryReturnsEmptyPageWithoutQueryingMapper() throws Exception {
    when(categoryService.findCategoryIdsIncludingChildren(9999L)).thenReturn(List.of());
    mockMvc
        .perform(get("/api/v1/sales").param("category_id", "9999"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items").isEmpty())
        .andExpect(jsonPath("$.data.has_next").value(false));
    verifyNoInteractions(publicSaleMapper);
  }
}
