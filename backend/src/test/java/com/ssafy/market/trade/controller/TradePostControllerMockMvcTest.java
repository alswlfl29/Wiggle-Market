package com.ssafy.market.trade.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberAuthWebConfig;
import com.ssafy.market.auth.security.MemberJwtService;
import com.ssafy.market.auth.security.MemberRoleMapper;
import com.ssafy.market.auth.security.SignedCsrfService;
import com.ssafy.market.common.config.WebCommonConfig;
import com.ssafy.market.common.dto.FileSummaryResponse;
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.file.domain.StoredFileRecord;
import com.ssafy.market.file.mapper.FileMapper;
import com.ssafy.market.meta.domain.Category;
import com.ssafy.market.meta.domain.Region;
import com.ssafy.market.meta.domain.RegionLevel;
import com.ssafy.market.meta.dto.response.RegionPathItemResponse;
import com.ssafy.market.meta.dto.response.RegionResponse;
import com.ssafy.market.meta.mapper.CategoryMapper;
import com.ssafy.market.meta.mapper.RegionMapper;
import com.ssafy.market.trade.domain.NewTradePostCommand;
import com.ssafy.market.trade.domain.TradePostLockRow;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.domain.TradeType;
import com.ssafy.market.trade.domain.UpdateTradePostCommand;
import com.ssafy.market.trade.dto.response.TradeDetailResponse;
import com.ssafy.market.trade.dto.response.TradeDetailViewerResponse;
import com.ssafy.market.trade.dto.response.TradeMemberResponse;
import com.ssafy.market.trade.mapper.TradePostMapper;
import com.ssafy.market.trade.service.TradeDetailService;
import com.ssafy.market.trade.service.TradePostService;
import jakarta.servlet.http.Cookie;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = TradePostController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  TradePostService.class
})
class TradePostControllerMockMvcTest {

  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";
  private static final String ORIGIN = "http://127.0.0.1:5173";
  private static final LocalDateTime T1 = LocalDateTime.of(2026, 12, 22, 7, 0, 0);

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TradePostMapper tradePostMapper;
  @MockitoBean private TradeDetailService tradeDetailService;
  @MockitoBean private CategoryMapper categoryMapper;
  @MockitoBean private RegionMapper regionMapper;
  @MockitoBean private FileMapper fileMapper;
  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;

  @Test
  void createsTradePostAndReturns201WithLocationHeader() throws Exception {
    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");
    when(categoryMapper.findById(11L))
        .thenReturn(Optional.of(new Category(11L, 1L, "BLOCK", "블록", 1)));
    when(regionMapper.findById(1101L))
        .thenReturn(Optional.of(new Region(1101L, 110L, "1168010100", "역삼동", RegionLevel.DONG)));
    when(fileMapper.findByIds(List.of(502L)))
        .thenReturn(
            List.of(
                new StoredFileRecord(
                    502L, 7L, "TRADE_IMAGE", "2026/12/22/502.jpg", "image/jpeg", 184320L, T1)));
    doAnswer(
            inv -> {
              NewTradePostCommand cmd = inv.getArgument(0);
              cmd.setId(101L);
              return 1;
            })
        .when(tradePostMapper)
        .insertTradePost(any(NewTradePostCommand.class));
    when(tradeDetailService.getTradeDetail(any(), any())).thenReturn(sampleDetail("101", 30000L));

    mockMvc
        .perform(
            post("/api/v1/trade-posts")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "trade_type": "USED",
                      "title": "유아 원목 블록 판매합니다",
                      "body": "사용 기간 3개월이며 보관 상태가 좋습니다.",
                      "category_id": "11",
                      "region_id": "1101",
                      "price": 30000,
                      "meeting_place": "역삼역 3번 출구 앞",
                      "image_ids": ["502"]
                    }
                    """))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/trade-posts/101"))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.id").value("101"))
        .andExpect(jsonPath("$.data.status").value("AVAILABLE"))
        .andExpect(jsonPath("$.data.viewer.is_author").value(true))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void rejectsUnknownFieldStringPriceAndNonMemberRole() throws Exception {
    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");

    mockMvc
        .perform(
            post("/api/v1/trade-posts")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "trade_type": "USED",
                      "title": "제목",
                      "body": "본문",
                      "category_id": "11",
                      "region_id": "1101",
                      "price": 30000,
                      "author_id": "999"
                    }
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"))
        .andExpect(jsonPath("$.error.fields[0].field").value("author_id"));

    mockMvc
        .perform(
            post("/api/v1/trade-posts")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "trade_type": "USED",
                      "title": "제목",
                      "body": "본문",
                      "category_id": "11",
                      "region_id": "1101",
                      "price": "30000"
                    }
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("price"));

    stubMemberAuth(20L, "SELLER", "seller-tok", "seller-csrf");
    mockMvc
        .perform(
            post("/api/v1/trade-posts")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "seller-csrf")
                .cookie(new Cookie("wm_auth", "seller-tok"), new Cookie("wm_csrf", "seller-csrf"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  }

  @Test
  void patchesTradePostAndHandlesConflictAndEmptyBody() throws Exception {
    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");

    mockMvc
        .perform(
            patch("/api/v1/trade-posts/101")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(
            Optional.of(
                new TradePostLockRow(
                    101L,
                    7L,
                    11L,
                    1101L,
                    TradeType.USED,
                    "기존 제목",
                    "기존 본문",
                    30000L,
                    "역삼역",
                    TradeStatus.AVAILABLE,
                    null)));
    when(fileMapper.findByIds(List.of(503L, 502L)))
        .thenReturn(
            List.of(
                new StoredFileRecord(502L, 7L, "TRADE_IMAGE", "a.jpg", "image/jpeg", 100L, T1),
                new StoredFileRecord(503L, 7L, "TRADE_IMAGE", "b.jpg", "image/jpeg", 100L, T1)));
    when(tradePostMapper.updateTradePost(any(UpdateTradePostCommand.class))).thenReturn(1);
    when(tradeDetailService.getTradeDetail(any(), any())).thenReturn(sampleDetail("101", 25000L));

    mockMvc
        .perform(
            patch("/api/v1/trade-posts/101")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "price": 25000,
                      "image_ids": ["503", "502"]
                    }
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("101"))
        .andExpect(jsonPath("$.data.price").value(25000));

    verify(tradePostMapper).deleteTradePostImages(101L);
    verify(tradePostMapper).insertTradePostImages(anyList());

    when(tradePostMapper.lockTradePostById(102L))
        .thenReturn(
            Optional.of(
                new TradePostLockRow(
                    102L,
                    7L,
                    11L,
                    1101L,
                    TradeType.USED,
                    "기존 제목",
                    "기존 본문",
                    30000L,
                    null,
                    TradeStatus.RESERVED,
                    null)));

    mockMvc
        .perform(
            patch("/api/v1/trade-posts/102")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"price": 20000}
                    """))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("TRADE_NOT_EDITABLE"));
  }

  @Test
  void deletesTradePostWith204AndRejectsUnauthenticatedOrReserved() throws Exception {
    mockMvc
        .perform(delete("/api/v1/trade-posts/101").header("Origin", ORIGIN))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(
            Optional.of(
                new TradePostLockRow(
                    101L,
                    7L,
                    11L,
                    1101L,
                    TradeType.USED,
                    "제목",
                    "본문",
                    30000L,
                    null,
                    TradeStatus.AVAILABLE,
                    null)));
    when(tradePostMapper.softDeleteTradePost(any(Long.class), any(LocalDateTime.class)))
        .thenReturn(1);

    mockMvc
        .perform(
            delete("/api/v1/trade-posts/101")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok")))
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));
  }

  private void stubMemberAuth(long memberId, String role, String authCookie, String csrfToken) {
    when(memberJwtService.verify(authCookie)).thenReturn(memberId);
    when(memberRoleMapper.findCurrentRole(memberId)).thenReturn(Optional.of(role));
    when(signedCsrfService.verify(authCookie, csrfToken, csrfToken)).thenReturn(true);
  }

  private TradeDetailResponse sampleDetail(String id, long price) {
    return new TradeDetailResponse(
        id,
        "유아 원목 블록 판매합니다",
        "USED",
        price,
        "AVAILABLE",
        new RegionResponse(
            "1101",
            "110",
            "1168010100",
            "역삼동",
            "DONG",
            List.of(new RegionPathItemResponse("1101", "역삼동", "DONG"))),
        "11",
        FileSummaryResponse.of(502L, "TRADE_IMAGE", "image/jpeg", 184320L, T1),
        "2026-12-22T07:00:00.000000Z",
        "2026-12-22T07:00:00.000000Z",
        "사용 기간 3개월이며 보관 상태가 좋습니다.",
        "역삼역 3번 출구 앞",
        List.of(FileSummaryResponse.of(502L, "TRADE_IMAGE", "image/jpeg", 184320L, T1)),
        new TradeMemberResponse("7", "육아친구"),
        new TradeDetailViewerResponse(true, true, true, false));
  }
}
