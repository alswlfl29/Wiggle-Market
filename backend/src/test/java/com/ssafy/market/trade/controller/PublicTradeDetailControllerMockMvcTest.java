package com.ssafy.market.trade.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.Mockito.verifyNoInteractions;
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
import com.ssafy.market.meta.dto.response.RegionPathItemResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.service.RegionService;
import com.ssafy.market.trade.domain.TradeDetailRow;
import com.ssafy.market.trade.domain.TradeImageRow;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.domain.TradeType;
import com.ssafy.market.trade.mapper.TradeDetailMapper;
import com.ssafy.market.trade.service.TradeDetailService;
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

@WebMvcTest(controllers = PublicTradeDetailController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  TradeDetailService.class
})
class PublicTradeDetailControllerMockMvcTest {

  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";
  private static final LocalDateTime T1 = LocalDateTime.of(2026, 12, 14, 1, 0, 0);

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TradeDetailMapper tradeDetailMapper;
  @MockitoBean private RegionService regionService;
  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;

  @Test
  void returnsPublicTradeDetailForAnonymousWithoutExposingReservationPartner() throws Exception {
    stubDetail(101L, 7L, TradeStatus.RESERVED);

    mockMvc
        .perform(get("/api/v1/trade-posts/101"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("101"))
        .andExpect(jsonPath("$.data.title").value("유아 원목 블록 판매합니다"))
        .andExpect(jsonPath("$.data.trade_type").value("USED"))
        .andExpect(jsonPath("$.data.price").value(30000))
        .andExpect(jsonPath("$.data.status").value("RESERVED"))
        .andExpect(jsonPath("$.data.region.id").value("1101"))
        .andExpect(jsonPath("$.data.region.name").value("역삼동"))
        .andExpect(jsonPath("$.data.category_id").value("11"))
        .andExpect(jsonPath("$.data.representative_image.id").value("502"))
        .andExpect(
            jsonPath("$.data.representative_image.content_url").value("/api/v1/files/502/content"))
        .andExpect(jsonPath("$.data.images.length()").value(2))
        .andExpect(jsonPath("$.data.images[0].id").value("502"))
        .andExpect(jsonPath("$.data.images[1].id").value("503"))
        .andExpect(jsonPath("$.data.body").value("사용 기간 3개월이며 보관 상태가 좋습니다."))
        .andExpect(jsonPath("$.data.meeting_place").value("역삼역 3번 출구 앞"))
        .andExpect(jsonPath("$.data.author.id").value("7"))
        .andExpect(jsonPath("$.data.author.nickname").value("육아친구"))
        .andExpect(jsonPath("$.data.viewer.is_author").value(false))
        .andExpect(jsonPath("$.data.viewer.can_edit").value(false))
        .andExpect(jsonPath("$.data.viewer.can_delete").value(false))
        .andExpect(jsonPath("$.data.viewer.can_message").value(false))
        .andExpect(jsonPath("$.data.reservation").doesNotExist())
        .andExpect(jsonPath("$.data.reserved_member").doesNotExist())
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void computesViewerFlagsForAuthorOtherMemberSellerAndExpiredToken() throws Exception {
    stubDetail(101L, 7L, TradeStatus.AVAILABLE);
    when(memberJwtService.verify("author-tok")).thenReturn(7L);
    when(memberRoleMapper.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));

    mockMvc
        .perform(get("/api/v1/trade-posts/101").cookie(new Cookie("wm_auth", "author-tok")))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.viewer.is_author").value(true))
        .andExpect(jsonPath("$.data.viewer.can_edit").value(true))
        .andExpect(jsonPath("$.data.viewer.can_delete").value(true))
        .andExpect(jsonPath("$.data.viewer.can_message").value(false));

    stubDetail(102L, 7L, TradeStatus.RESERVED);
    mockMvc
        .perform(get("/api/v1/trade-posts/102").cookie(new Cookie("wm_auth", "author-tok")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.viewer.is_author").value(true))
        .andExpect(jsonPath("$.data.viewer.can_edit").value(false))
        .andExpect(jsonPath("$.data.viewer.can_delete").value(false))
        .andExpect(jsonPath("$.data.viewer.can_message").value(false));

    when(memberJwtService.verify("other-tok")).thenReturn(8L);
    when(memberRoleMapper.findCurrentRole(8L)).thenReturn(Optional.of("MEMBER"));

    mockMvc
        .perform(get("/api/v1/trade-posts/102").cookie(new Cookie("wm_auth", "other-tok")))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.viewer.is_author").value(false))
        .andExpect(jsonPath("$.data.viewer.can_edit").value(false))
        .andExpect(jsonPath("$.data.viewer.can_delete").value(false))
        .andExpect(jsonPath("$.data.viewer.can_message").value(true));

    stubDetail(103L, 7L, TradeStatus.COMPLETED);
    mockMvc
        .perform(get("/api/v1/trade-posts/103").cookie(new Cookie("wm_auth", "other-tok")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.viewer.is_author").value(false))
        .andExpect(jsonPath("$.data.viewer.can_message").value(false));

    when(memberJwtService.verify("seller-tok")).thenReturn(20L);
    when(memberRoleMapper.findCurrentRole(20L)).thenReturn(Optional.of("SELLER"));
    mockMvc
        .perform(get("/api/v1/trade-posts/101").cookie(new Cookie("wm_auth", "seller-tok")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.viewer.is_author").value(false))
        .andExpect(jsonPath("$.data.viewer.can_edit").value(false))
        .andExpect(jsonPath("$.data.viewer.can_delete").value(false))
        .andExpect(jsonPath("$.data.viewer.can_message").value(false));

    when(memberJwtService.verify("expired-tok")).thenThrow(new InvalidMemberTokenException(true));
    mockMvc
        .perform(get("/api/v1/trade-posts/101").cookie(new Cookie("wm_auth", "expired-tok")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.viewer.is_author").value(false))
        .andExpect(jsonPath("$.data.viewer.can_message").value(false));
  }

  @Test
  void returns404ForDeletedOrMissingPostAnd400ForInvalidPostId() throws Exception {
    when(tradeDetailMapper.findPublicTradeDetailById(999L)).thenReturn(Optional.empty());

    mockMvc
        .perform(get("/api/v1/trade-posts/999"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));

    mockMvc
        .perform(get("/api/v1/trade-posts/not-a-number"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("post_id"));

    mockMvc
        .perform(get("/api/v1/trade-posts/0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("post_id"));

    verifyNoInteractions(regionService);
  }

  private void stubDetail(long postId, long authorId, TradeStatus status) {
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
    when(tradeDetailMapper.findPublicTradeDetailById(postId))
        .thenReturn(
            Optional.of(
                new TradeDetailRow(
                    postId,
                    "유아 원목 블록 판매합니다",
                    TradeType.USED,
                    30000L,
                    status,
                    1101L,
                    11L,
                    "사용 기간 3개월이며 보관 상태가 좋습니다.",
                    "역삼역 3번 출구 앞",
                    authorId,
                    "육아친구",
                    T1,
                    T1)));
    when(tradeDetailMapper.findTradePostImages(postId))
        .thenReturn(
            List.of(
                new TradeImageRow(502L, "TRADE_IMAGE", "image/jpeg", 184320L, T1, 0),
                new TradeImageRow(503L, "TRADE_IMAGE", "image/png", 92160L, T1, 1)));
  }
}
