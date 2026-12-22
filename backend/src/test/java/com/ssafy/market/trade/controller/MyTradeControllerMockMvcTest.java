package com.ssafy.market.trade.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.meta.dto.response.RegionPathItemResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.service.RegionService;
import com.ssafy.market.trade.domain.MyTradeHistoryRow;
import com.ssafy.market.trade.domain.MyTradePostRow;
import com.ssafy.market.trade.domain.TradePerspective;
import com.ssafy.market.trade.domain.TradeReservationStatus;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.domain.TradeType;
import com.ssafy.market.trade.mapper.MyTradeMapper;
import com.ssafy.market.trade.service.MyTradeService;
import jakarta.servlet.http.Cookie;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = MyTradeController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  MyTradeService.class
})
class MyTradeControllerMockMvcTest {

  private static final LocalDateTime T1 = LocalDateTime.of(2026, 12, 14, 1, 0, 0);
  private static final LocalDateTime T2 = LocalDateTime.of(2026, 12, 14, 2, 0, 0);
  private static final LocalDateTime T3 = LocalDateTime.of(2026, 12, 14, 3, 0, 0);

  @Autowired private MockMvc mockMvc;

  @MockitoBean private MyTradeMapper myTradeMapper;
  @MockitoBean private RegionService regionService;
  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;

  @Test
  void enforcesMemberRoleAuthenticationForMyTradePostsAndMyTrades() throws Exception {
    mockMvc
        .perform(get("/api/v1/me/trade-posts"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    mockMvc
        .perform(get("/api/v1/me/trades").param("perspective", "AUTHOR"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    when(memberJwtService.verify("seller-tok")).thenReturn(20L);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));

    mockMvc
        .perform(get("/api/v1/me/trade-posts").cookie(new Cookie("wm_auth", "seller-tok")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    mockMvc
        .perform(
            get("/api/v1/me/trades")
                .param("perspective", "AUTHOR")
                .cookie(new Cookie("wm_auth", "seller-tok")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    verifyNoInteractions(myTradeMapper);
  }

  @Test
  void returnsMyTradePostsWithConversationAndNewMessageCounts() throws Exception {
    stubMemberAuth(7L, "member-tok");
    stubYeoksamRegion();

    MyTradePostRow row1 =
        new MyTradePostRow(
            101L,
            "유아 원목 블록 판매합니다",
            TradeType.USED,
            30000L,
            TradeStatus.AVAILABLE,
            1101L,
            11L,
            502L,
            "TRADE_IMAGE",
            "image/jpeg",
            184320L,
            T1,
            T1,
            T1,
            3,
            2);
    MyTradePostRow extraRow =
        new MyTradePostRow(
            100L,
            "무료 나눔 그림책",
            TradeType.GIVEAWAY,
            0L,
            TradeStatus.AVAILABLE,
            1101L,
            11L,
            null,
            null,
            null,
            null,
            null,
            T1,
            T1,
            0,
            0);

    when(myTradeMapper.findMyTradePosts(7L, "%블록%", TradeStatus.AVAILABLE, 2, 0L))
        .thenReturn(List.of(row1, extraRow));

    mockMvc
        .perform(
            get("/api/v1/me/trade-posts")
                .cookie(new Cookie("wm_auth", "member-tok"))
                .param("q", "블록")
                .param("status", "AVAILABLE")
                .param("page", "1")
                .param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].id").value("101"))
        .andExpect(jsonPath("$.data.items[0].status").value("AVAILABLE"))
        .andExpect(jsonPath("$.data.items[0].region.id").value("1101"))
        .andExpect(jsonPath("$.data.items[0].conversation_count").value(3))
        .andExpect(jsonPath("$.data.items[0].new_message_count").value(2))
        .andExpect(jsonPath("$.data.has_next").value(true));

    verify(myTradeMapper).findMyTradePosts(7L, "%블록%", TradeStatus.AVAILABLE, 2, 0L);
  }

  @Test
  void returnsSeparateReservationHistoryRowsAndMinimalContextForDeletedPost() throws Exception {
    stubMemberAuth(7L, "author-tok");
    stubYeoksamRegion();

    // Cancelled reservation followed by re-reservation on the same post -> two separate history
    // rows
    MyTradeHistoryRow reReserved =
        new MyTradeHistoryRow(
            101L,
            "유아 원목 블록 판매합니다",
            TradeType.USED,
            30000L,
            TradeStatus.RESERVED,
            1101L,
            11L,
            null,
            502L,
            "TRADE_IMAGE",
            "image/jpeg",
            184320L,
            T1,
            T1,
            T2,
            212L,
            9L,
            "새예약자",
            TradeReservationStatus.RESERVED,
            T3,
            null);
    MyTradeHistoryRow cancelledEarlier =
        new MyTradeHistoryRow(
            101L,
            "유아 원목 블록 판매합니다",
            TradeType.USED,
            30000L,
            TradeStatus.RESERVED,
            1101L,
            11L,
            null,
            502L,
            "TRADE_IMAGE",
            "image/jpeg",
            184320L,
            T1,
            T1,
            T2,
            211L,
            8L,
            "블록사랑",
            TradeReservationStatus.CANCELLED,
            T1,
            T2);
    // Deleted post referenced by a historical cancelled reservation -> minimal context only
    MyTradeHistoryRow deletedPostHistory =
        new MyTradeHistoryRow(
            105L,
            "삭제된 나눔 글",
            TradeType.GIVEAWAY,
            0L,
            TradeStatus.AVAILABLE,
            1101L,
            11L,
            T3,
            null,
            null,
            null,
            null,
            null,
            T1,
            T3,
            205L,
            8L,
            "블록사랑",
            TradeReservationStatus.CANCELLED,
            T1,
            T2);

    when(myTradeMapper.findMyTradeHistories(
            eq(7L), eq(TradePerspective.AUTHOR), isNull(), eq(21), eq(0L)))
        .thenReturn(List.of(reReserved, cancelledEarlier, deletedPostHistory));

    mockMvc
        .perform(
            get("/api/v1/me/trades")
                .cookie(new Cookie("wm_auth", "author-tok"))
                .param("perspective", "AUTHOR"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.items.length()").value(3))
        .andExpect(jsonPath("$.data.items[0].reservation.id").value("212"))
        .andExpect(jsonPath("$.data.items[0].reservation.status").value("RESERVED"))
        .andExpect(jsonPath("$.data.items[0].reservation.ended_at").value(nullValue()))
        .andExpect(jsonPath("$.data.items[0].post.deleted").value(false))
        .andExpect(jsonPath("$.data.items[0].post.region.id").value("1101"))
        .andExpect(jsonPath("$.data.items[0].perspective").value("AUTHOR"))
        .andExpect(jsonPath("$.data.items[1].reservation.id").value("211"))
        .andExpect(jsonPath("$.data.items[1].reservation.status").value("CANCELLED"))
        .andExpect(jsonPath("$.data.items[1].reservation.reserved_member.nickname").value("블록사랑"))
        .andExpect(jsonPath("$.data.items[2].post.id").value("105"))
        .andExpect(jsonPath("$.data.items[2].post.title").value("삭제된 나눔 글"))
        .andExpect(jsonPath("$.data.items[2].post.status").value("AVAILABLE"))
        .andExpect(jsonPath("$.data.items[2].post.deleted").value(true))
        .andExpect(jsonPath("$.data.items[2].post.region").value(nullValue()))
        .andExpect(jsonPath("$.data.items[2].post.representative_image").value(nullValue()))
        .andExpect(jsonPath("$.data.has_next").value(false));
  }

  @Test
  void rejectsInvalidQueryParametersForMyTradePostsAndMyTrades() throws Exception {
    stubMemberAuth(7L, "member-tok");

    mockMvc
        .perform(
            get("/api/v1/me/trade-posts")
                .cookie(new Cookie("wm_auth", "member-tok"))
                .param("status", "CANCELLED"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("status"));

    mockMvc
        .perform(get("/api/v1/me/trades").cookie(new Cookie("wm_auth", "member-tok")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("perspective"));

    mockMvc
        .perform(
            get("/api/v1/me/trades")
                .cookie(new Cookie("wm_auth", "member-tok"))
                .param("perspective", "PARTNER")
                .param("status", "AVAILABLE"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("status"));

    verifyNoInteractions(myTradeMapper);
  }

  private void stubMemberAuth(long memberId, String token) {
    when(memberJwtService.verify(token)).thenReturn(memberId);
    when(memberRoleMapper.findCurrentRole(memberId)).thenReturn(Optional.of("MEMBER"));
  }

  private void stubYeoksamRegion() {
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
  }
}
