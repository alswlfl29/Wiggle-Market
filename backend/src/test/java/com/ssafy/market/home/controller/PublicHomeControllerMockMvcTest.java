package com.ssafy.market.home.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.mapper.AuthMemberMapper;
import com.ssafy.market.auth.security.InvalidMemberTokenException;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.crypto.PiiCipher;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.masking.PiiViewMapper;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.home.service.PublicHomeQueryService;
import com.ssafy.market.meta.dto.response.RegionPathItemResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.service.CategoryService;
import com.ssafy.market.meta.service.RegionService;
import com.ssafy.market.sale.domain.HomeSaleQuery;
import com.ssafy.market.sale.domain.SaleDisplayStatus;
import com.ssafy.market.sale.domain.SaleSummaryRow;
import com.ssafy.market.sale.mapper.PublicSaleMapper;
import com.ssafy.market.trade.domain.TradeListQuery;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.domain.TradeSummaryRow;
import com.ssafy.market.trade.domain.TradeType;
import com.ssafy.market.trade.mapper.PublicTradeMapper;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = PublicHomeController.class)
@Import({
  WebCommonConfig.class,
  PublicHomeControllerMockMvcTest.FixedClockConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  PiiViewMapper.class,
  PublicHomeQueryService.class
})
class PublicHomeControllerMockMvcTest {

  // 2026-12-21T15:30:00Z == 2026-12-22 00:30:00 Asia/Seoul
  private static final Instant FIXED_NOW = Instant.parse("2026-12-21T15:30:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private PublicSaleMapper publicSaleMapper;
  @MockitoBean private PublicTradeMapper publicTradeMapper;
  @MockitoBean private CategoryService categoryService;
  @MockitoBean private RegionService regionService;
  @MockitoBean private PiiCipher piiCipher;
  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private AuthMemberMapper authMemberMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;

  @Test
  void anonymousHomeQueriesOnSaleAndScheduledCapsAtFiveAndExcludesPrivateFields() throws Exception {
    List<SaleSummaryRow> sixOnSale =
        IntStream.rangeClosed(1, 6)
            .mapToObj(i ->
                saleRow(
                    800L + i,
                    LocalDateTime.of(2026, 12, 20, 15, 0),
                    LocalDateTime.of(2026, 12, 22, 10, 0)))
            .toList();
    List<SaleSummaryRow> sixUpcoming =
        IntStream.rangeClosed(1, 6)
            .mapToObj(i ->
                saleRow(
                    900L + i,
                    LocalDateTime.of(2026, 12, 21, 18, 0),
                    LocalDateTime.of(2026, 12, 23, 10, 0)))
            .toList();
    List<TradeSummaryRow> sixTrades =
        IntStream.rangeClosed(1, 6).mapToObj(i -> tradeRow(100L + i, 1101L)).toList();

    when(publicSaleMapper.findHomeSales(any())).thenReturn(sixOnSale, sixUpcoming);
    when(publicTradeMapper.findPublicTradePosts(any())).thenReturn(sixTrades);
    when(regionService.findRegionResponseById(1101L)).thenReturn(yeoksamRegion());

    String body =
        mockMvc
            .perform(get("/api/v1/home"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.today_sales.length()").value(5))
            .andExpect(jsonPath("$.data.today_sales[0].display_status").value("ON_SALE"))
            .andExpect(jsonPath("$.data.upcoming_sales.length()").value(5))
            .andExpect(jsonPath("$.data.upcoming_sales[0].display_status").value("SCHEDULED"))
            .andExpect(jsonPath("$.data.nearby_trades.length()").value(5))
            .andExpect(jsonPath("$.data.nearby_trades[0].region.name").value("역삼동"))
            .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body)
        .doesNotContain("viewer")
        .doesNotContain("remaining_limit")
        .doesNotContain("questions")
        .doesNotContain("road_address");

    ArgumentCaptor<HomeSaleQuery> saleCaptor = ArgumentCaptor.forClass(HomeSaleQuery.class);
    verify(publicSaleMapper, times(2)).findHomeSales(saleCaptor.capture());
    HomeSaleQuery onSaleQuery = saleCaptor.getAllValues().get(0);
    HomeSaleQuery upcomingQuery = saleCaptor.getAllValues().get(1);
    assertThat(onSaleQuery.displayStatus()).isEqualTo(SaleDisplayStatus.ON_SALE);
    assertThat(onSaleQuery.nowUtc()).isEqualTo(LocalDateTime.of(2026, 12, 21, 15, 30));
    assertThat(onSaleQuery.limit()).isEqualTo(5);
    assertThat(upcomingQuery.displayStatus()).isEqualTo(SaleDisplayStatus.SCHEDULED);
    assertThat(upcomingQuery.nowUtc()).isEqualTo(LocalDateTime.of(2026, 12, 21, 15, 30));
    assertThat(upcomingQuery.limit()).isEqualTo(5);

    ArgumentCaptor<TradeListQuery> tradeCaptor = ArgumentCaptor.forClass(TradeListQuery.class);
    verify(publicTradeMapper).findPublicTradePosts(tradeCaptor.capture());
    assertThat(tradeCaptor.getValue().regionIds()).isNull();
    assertThat(tradeCaptor.getValue().limitPlusOne()).isEqualTo(5);
  }

  @Test
  void regionPriorityUsesRequestedRegionFirstThenLoggedInMemberRegionThenGlobalLatest()
      throws Exception {
    when(publicSaleMapper.findHomeSales(any())).thenReturn(List.of());
    when(publicTradeMapper.findPublicTradePosts(any())).thenReturn(List.of());

    // 1) Requested region_id overrides logged-in MEMBER region
    when(regionService.findDescendantRegionIdsOrEmpty(200L)).thenReturn(List.of(200L, 2001L));
    mockMvc
        .perform(
            get("/api/v1/home")
                .param("region_id", "200")
                .cookie(new Cookie("wm_auth", "member-jwt")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.nearby_trades").isEmpty());

    // 2) No region_id + authenticated MEMBER -> uses members.region string
    when(memberJwtService.verify("member-jwt")).thenReturn(7L);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));
    when(authMemberMapper.findRegionById(7L)).thenReturn(Optional.of("역삼동"));
    when(regionService.findDescendantRegionIdsByMemberRegionName("역삼동")).thenReturn(List.of(1101L));
    mockMvc
        .perform(get("/api/v1/home").cookie(new Cookie("wm_auth", "member-jwt")))
        .andExpect(status().isOk());

    // 3) Expired/invalid auth cookie -> falls back to global latest without 401
    when(memberJwtService.verify("expired-jwt")).thenThrow(new InvalidMemberTokenException(true));
    mockMvc
        .perform(get("/api/v1/home").cookie(new Cookie("wm_auth", "expired-jwt")))
        .andExpect(status().isOk());

    ArgumentCaptor<TradeListQuery> captor = ArgumentCaptor.forClass(TradeListQuery.class);
    verify(publicTradeMapper, times(3)).findPublicTradePosts(captor.capture());
    assertThat(captor.getAllValues().get(0).regionIds()).containsExactly(200L, 2001L);
    assertThat(captor.getAllValues().get(1).regionIds()).containsExactly(1101L);
    assertThat(captor.getAllValues().get(2).regionIds()).isNull();
  }

  @Test
  void invalidQueryParamsReturn400InvalidInput() throws Exception {
    mockMvc
        .perform(get("/api/v1/home").param("region_id", "abc").param("category_id", "0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    verifyNoInteractions(publicSaleMapper, publicTradeMapper);
  }

  private static SaleSummaryRow saleRow(long id, LocalDateTime startsAt, LocalDateTime endsAt) {
    return new SaleSummaryRow(
        id,
        id + 1000,
        "블록 " + id,
        11L,
        20L,
        "꼬물 상점",
        "안전 완구",
        "0212345678",
        null,
        null,
        null,
        null,
        null,
        null,
        24000L,
        3000L,
        startsAt,
        endsAt,
        30,
        1,
        1,
        false);
  }

  private static TradeSummaryRow tradeRow(long id, long regionId) {
    return new TradeSummaryRow(
        id,
        "중고 유모차 " + id,
        TradeType.USED,
        30000L,
        TradeStatus.AVAILABLE,
        regionId,
        11L,
        null,
        null,
        null,
        null,
        null,
        LocalDateTime.of(2026, 12, 21, 10, 0),
        LocalDateTime.of(2026, 12, 21, 10, 0));
  }

  private static RegionResponse yeoksamRegion() {
    return new RegionResponse(
        "1101",
        "110",
        "1168010100",
        "역삼동",
        "DONG",
        List.of(
            new RegionPathItemResponse("1", "서울특별시", "SIDO"),
            new RegionPathItemResponse("110", "강남구", "SIGUNGU"),
            new RegionPathItemResponse("1101", "역삼동", "DONG")));
  }

  @TestConfiguration
  static class FixedClockConfig {
    @Bean
    @Primary
    Clock fixedClock() {
      return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    }
  }
}
