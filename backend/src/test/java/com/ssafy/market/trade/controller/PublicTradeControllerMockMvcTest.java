package com.ssafy.market.trade.controller;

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
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.meta.dto.response.RegionPathItemResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.service.CategoryService;
import com.ssafy.market.meta.service.RegionService;
import com.ssafy.market.trade.domain.TradeListQuery;
import com.ssafy.market.trade.domain.TradeSort;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.domain.TradeSummaryRow;
import com.ssafy.market.trade.domain.TradeType;
import com.ssafy.market.trade.mapper.PublicTradeMapper;
import com.ssafy.market.trade.service.PublicTradeQueryService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = PublicTradeController.class)
@Import({
  WebCommonConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  PublicTradeQueryService.class
})
class PublicTradeControllerMockMvcTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private PublicTradeMapper publicTradeMapper;
  @MockitoBean private CategoryService categoryService;
  @MockitoBean private RegionService regionService;
  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;

  @Test
  void returnsFilteredSortedTradePostsWithDescendantRegionsAndZeroWonTypeDistinction()
      throws Exception {
    when(categoryService.findCategoryIdsIncludingChildren(11L)).thenReturn(List.of(11L));
    when(regionService.findDescendantRegionIdsOrEmpty(110L)).thenReturn(List.of(110L, 1101L));
    RegionResponse yeoksam =
        new RegionResponse(
            "1101",
            "110",
            "1168010100",
            "역삼동",
            "DONG",
            List.of(
                new RegionPathItemResponse("1", "서울특별시", "SIDO"),
                new RegionPathItemResponse("110", "강남구", "SIGUNGU"),
                new RegionPathItemResponse("1101", "역삼동", "DONG")));
    when(regionService.findRegionResponseById(1101L)).thenReturn(yeoksam);

    TradeSummaryRow usedZeroWon =
        new TradeSummaryRow(
            101L,
            "중고 0원 블록",
            TradeType.USED,
            0L,
            TradeStatus.AVAILABLE,
            1101L,
            11L,
            502L,
            "TRADE_IMAGE",
            "image/jpeg",
            120000L,
            LocalDateTime.of(2026, 12, 14, 1, 0),
            LocalDateTime.of(2026, 12, 14, 1, 0),
            LocalDateTime.of(2026, 12, 14, 1, 0));
    TradeSummaryRow extraRow =
        new TradeSummaryRow(
            102L,
            "중고 0원 블록 2",
            TradeType.USED,
            0L,
            TradeStatus.RESERVED,
            1101L,
            11L,
            null,
            null,
            null,
            null,
            null,
            LocalDateTime.of(2026, 12, 14, 1, 0),
            LocalDateTime.of(2026, 12, 14, 1, 0));
    when(publicTradeMapper.findPublicTradePosts(any())).thenReturn(List.of(usedZeroWon, extraRow));

    mockMvc
        .perform(
            get("/api/v1/trade-posts")
                .param("q", "블록")
                .param("trade_type", "USED")
                .param("category_id", "11")
                .param("region_id", "110")
                .param("min_price", "0")
                .param("max_price", "0")
                .param("exclude_completed", "true")
                .param("sort", "PRICE_ASC")
                .param("page", "1")
                .param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].id").value("101"))
        .andExpect(jsonPath("$.data.items[0].trade_type").value("USED"))
        .andExpect(jsonPath("$.data.items[0].price").value(0))
        .andExpect(jsonPath("$.data.items[0].status").value("AVAILABLE"))
        .andExpect(jsonPath("$.data.items[0].region.id").value("1101"))
        .andExpect(jsonPath("$.data.items[0].region.name").value("역삼동"))
        .andExpect(
            jsonPath("$.data.items[0].representative_image.content_url")
                .value("/api/v1/files/502/content"))
        .andExpect(jsonPath("$.data.has_next").value(true));

    ArgumentCaptor<TradeListQuery> captor = ArgumentCaptor.forClass(TradeListQuery.class);
    verify(publicTradeMapper).findPublicTradePosts(captor.capture());
    TradeListQuery query = captor.getValue();
    assertThat(query.tradeType()).isEqualTo(TradeType.USED);
    assertThat(query.regionIds()).containsExactly(110L, 1101L);
    assertThat(query.minPrice()).isZero();
    assertThat(query.maxPrice()).isZero();
    assertThat(query.excludeCompleted()).isTrue();
    assertThat(query.sort()).isEqualTo(TradeSort.PRICE_ASC);
  }

  @Test
  void rejectsInvalidSortInvalidTradeTypeAndInvalidRegionId() throws Exception {
    mockMvc
        .perform(get("/api/v1/trade-posts").param("sort", "STARTS_ASC"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("sort"));

    mockMvc
        .perform(get("/api/v1/trade-posts").param("trade_type", "FREE"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("trade_type"));

    mockMvc
        .perform(get("/api/v1/trade-posts").param("region_id", "서울특별시강남구"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("region_id"));

    verifyNoInteractions(publicTradeMapper);
  }

  @Test
  void unknownRegionReturnsEmptyPageWithoutQueryingMapper() throws Exception {
    when(regionService.findDescendantRegionIdsOrEmpty(9999L)).thenReturn(List.of());
    mockMvc
        .perform(get("/api/v1/trade-posts").param("region_id", "9999"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items").isEmpty())
        .andExpect(jsonPath("$.data.has_next").value(false));
    verifyNoInteractions(publicTradeMapper);
  }
}
