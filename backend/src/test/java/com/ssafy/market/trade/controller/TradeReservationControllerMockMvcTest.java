package com.ssafy.market.trade.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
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
import com.ssafy.market.common.error.GlobalExceptionHandler;
import com.ssafy.market.common.response.ApiResponseWrappingAdvice;
import com.ssafy.market.common.web.RequestTrackingFilter;
import com.ssafy.market.message.service.ConversationStreamPublisher;
import com.ssafy.market.trade.domain.ConversationLockRow;
import com.ssafy.market.trade.domain.NewSystemMessageCommand;
import com.ssafy.market.trade.domain.NewTradeReservationCommand;
import com.ssafy.market.trade.domain.SystemMessageRow;
import com.ssafy.market.trade.domain.TradePostLockRow;
import com.ssafy.market.trade.domain.TradeReservationRow;
import com.ssafy.market.trade.domain.TradeReservationStatus;
import com.ssafy.market.trade.domain.TradeStatus;
import com.ssafy.market.trade.domain.TradeType;
import com.ssafy.market.trade.mapper.TradePostMapper;
import com.ssafy.market.trade.mapper.TradeReservationMapper;
import com.ssafy.market.trade.service.TradeReservationService;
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

@WebMvcTest(controllers = TradeReservationController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  TradeReservationService.class
})
class TradeReservationControllerMockMvcTest {

  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";
  private static final String ORIGIN = "http://127.0.0.1:5173";
  private static final LocalDateTime T1 = LocalDateTime.of(2026, 12, 22, 8, 0, 0);

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TradePostMapper tradePostMapper;
  @MockitoBean private TradeReservationMapper tradeReservationMapper;
  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;
  @MockitoBean private ConversationStreamPublisher streamPublisher;

  @Test
  void confirmsReservationAndReturns201WithWrappedContract() throws Exception {
    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.AVAILABLE)));
    when(tradeReservationMapper.lockReservationsByPostId(101L)).thenReturn(List.of());
    when(tradeReservationMapper.lockConversationById(401L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 12L, T1)));
    when(memberRoleMapper.findCurrentRole(8L)).thenReturn(Optional.of("MEMBER"));
    when(tradeReservationMapper.findMemberNicknameById(8L)).thenReturn(Optional.of("블록사랑"));
    when(tradeReservationMapper.markPostReserved(eq(101L), any())).thenReturn(1);
    doAnswer(
            inv -> {
              NewTradeReservationCommand cmd = inv.getArgument(0);
              cmd.setId(211L);
              return 1;
            })
        .when(tradeReservationMapper)
        .insertReservation(any(NewTradeReservationCommand.class));
    doAnswer(
            inv -> {
              NewSystemMessageCommand cmd = inv.getArgument(0);
              cmd.setId(512L);
              return 1;
            })
        .when(tradeReservationMapper)
        .insertSystemMessage(any(NewSystemMessageCommand.class));
    when(tradeReservationMapper.advanceConversationLastMessage(eq(401L), eq(13L), any()))
        .thenReturn(1);

    mockMvc
        .perform(
            post("/api/v1/trade-posts/101/reservations")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "conversation_id": "401",
                      "expected_latest_reservation_id": null
                    }
                    """))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/trade-posts/101/reservations/211"))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.data.reservation.id").value("211"))
        .andExpect(jsonPath("$.data.reservation.post_id").value("101"))
        .andExpect(jsonPath("$.data.reservation.reserved_member.id").value("8"))
        .andExpect(jsonPath("$.data.reservation.reserved_member.nickname").value("블록사랑"))
        .andExpect(jsonPath("$.data.reservation.status").value("RESERVED"))
        .andExpect(jsonPath("$.data.reservation.created_at", matchesPattern(UTC_MICROS_REGEX)))
        .andExpect(jsonPath("$.data.reservation.ended_at").value(nullValue()))
        .andExpect(jsonPath("$.data.post_status").value("RESERVED"))
        .andExpect(jsonPath("$.data.system_message.id").value("512"))
        .andExpect(jsonPath("$.data.system_message.conversation_id").value("401"))
        .andExpect(jsonPath("$.data.system_message.kind").value("SYSTEM"))
        .andExpect(jsonPath("$.data.system_message.sender").value(nullValue()))
        .andExpect(jsonPath("$.data.system_message.sequence_no").value("13"))
        .andExpect(jsonPath("$.data.system_message.body").value("거래가 예약되었습니다."))
        .andExpect(jsonPath("$.data.system_message.system_event").value("RESERVED"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time", matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void returns200OnSameConversationReplay() throws Exception {
    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.RESERVED)));
    when(tradeReservationMapper.lockReservationsByPostId(101L))
        .thenReturn(
            List.of(
                new TradeReservationRow(
                    211L, 101L, 8L, TradeReservationStatus.RESERVED, T1, null)));
    when(tradeReservationMapper.lockConversationById(401L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 13L, T1)));
    when(memberRoleMapper.findCurrentRole(8L)).thenReturn(Optional.of("MEMBER"));
    when(tradeReservationMapper.findSystemMessage(401L, 211L, "RESERVED"))
        .thenReturn(
            Optional.of(
                new SystemMessageRow(512L, 401L, "SYSTEM", 13L, "거래가 예약되었습니다.", "RESERVED", T1)));
    when(tradeReservationMapper.findMemberNicknameById(8L)).thenReturn(Optional.of("블록사랑"));

    mockMvc
        .perform(
            post("/api/v1/trade-posts/101/reservations")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "conversation_id": "401",
                      "expected_latest_reservation_id": null
                    }
                    """))
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist("Location"))
        .andExpect(jsonPath("$.data.reservation.id").value("211"))
        .andExpect(jsonPath("$.data.post_status").value("RESERVED"))
        .andExpect(jsonPath("$.data.system_message.id").value("512"));
  }

  @Test
  void rejectsOmittedExpectedLatestReservationIdKeyWith400() throws Exception {
    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");

    mockMvc
        .perform(
            post("/api/v1/trade-posts/101/reservations")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "conversation_id": "401"
                    }
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("expected_latest_reservation_id"));
  }

  @Test
  void rejectsUnknownFieldWith400() throws Exception {
    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");

    mockMvc
        .perform(
            post("/api/v1/trade-posts/101/reservations")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "conversation_id": "401",
                      "expected_latest_reservation_id": null,
                      "extra": true
                    }
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"));
  }

  @Test
  void rejectsUnauthenticatedWith401AndSellerRoleWith403() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/trade-posts/101/reservations")
                .header("Origin", ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "conversation_id": "401",
                      "expected_latest_reservation_id": null
                    }
                    """))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    stubMemberAuth(20L, "SELLER", "seller-tok", "csrf-seller");
    mockMvc
        .perform(
            post("/api/v1/trade-posts/101/reservations")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-seller")
                .cookie(new Cookie("wm_auth", "seller-tok"), new Cookie("wm_csrf", "csrf-seller"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "conversation_id": "401",
                      "expected_latest_reservation_id": null
                    }
                    """))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  }

  @Test
  void cancelsReservationAndReturns200WithWrappedContract() throws Exception {
    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");
    when(tradeReservationMapper.findPostIdByReservationId(211L)).thenReturn(Optional.of(101L));
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.RESERVED)));
    when(tradeReservationMapper.lockReservationsByPostId(101L))
        .thenReturn(
            List.of(
                new TradeReservationRow(
                    211L, 101L, 8L, TradeReservationStatus.RESERVED, T1, null)));
    when(tradeReservationMapper.lockConversationByPostAndRequester(101L, 8L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 12L, T1)));
    when(tradeReservationMapper.findMemberNicknameById(8L)).thenReturn(Optional.of("블록사랑"));
    when(tradeReservationMapper.markReservationCancelled(eq(211L), eq(7L), any())).thenReturn(1);
    when(tradeReservationMapper.markPostAvailable(eq(101L), any())).thenReturn(1);
    doAnswer(
            inv -> {
              NewSystemMessageCommand cmd = inv.getArgument(0);
              cmd.setId(512L);
              return 1;
            })
        .when(tradeReservationMapper)
        .insertSystemMessage(any(NewSystemMessageCommand.class));
    when(tradeReservationMapper.advanceConversationLastMessage(eq(401L), eq(13L), any()))
        .thenReturn(1);

    mockMvc
        .perform(
            post("/api/v1/trade-reservations/211/cancel")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok")))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.data.reservation.id").value("211"))
        .andExpect(jsonPath("$.data.reservation.post_id").value("101"))
        .andExpect(jsonPath("$.data.reservation.reserved_member.id").value("8"))
        .andExpect(jsonPath("$.data.reservation.reserved_member.nickname").value("블록사랑"))
        .andExpect(jsonPath("$.data.reservation.status").value("CANCELLED"))
        .andExpect(jsonPath("$.data.reservation.created_at", matchesPattern(UTC_MICROS_REGEX)))
        .andExpect(jsonPath("$.data.reservation.ended_at", matchesPattern(UTC_MICROS_REGEX)))
        .andExpect(jsonPath("$.data.post_status").value("AVAILABLE"))
        .andExpect(jsonPath("$.data.system_message.id").value("512"))
        .andExpect(jsonPath("$.data.system_message.conversation_id").value("401"))
        .andExpect(jsonPath("$.data.system_message.kind").value("SYSTEM"))
        .andExpect(jsonPath("$.data.system_message.sender").value(nullValue()))
        .andExpect(jsonPath("$.data.system_message.sequence_no").value("13"))
        .andExpect(jsonPath("$.data.system_message.body").value("거래 예약이 취소되었습니다."))
        .andExpect(jsonPath("$.data.system_message.system_event").value("CANCELLED"))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time", matchesPattern(UTC_MICROS_REGEX)));
  }

  @Test
  void completesReservationAndReturns200WithWrappedContract() throws Exception {
    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");
    when(tradeReservationMapper.findPostIdByReservationId(211L)).thenReturn(Optional.of(101L));
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.RESERVED)));
    when(tradeReservationMapper.lockReservationsByPostId(101L))
        .thenReturn(
            List.of(
                new TradeReservationRow(
                    211L, 101L, 8L, TradeReservationStatus.RESERVED, T1, null)));
    when(tradeReservationMapper.lockConversationByPostAndRequester(101L, 8L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 12L, T1)));
    when(tradeReservationMapper.findMemberNicknameById(8L)).thenReturn(Optional.of("블록사랑"));
    when(tradeReservationMapper.markReservationCompleted(eq(211L), any())).thenReturn(1);
    when(tradeReservationMapper.markPostCompleted(eq(101L), any())).thenReturn(1);
    doAnswer(
            inv -> {
              NewSystemMessageCommand cmd = inv.getArgument(0);
              cmd.setId(512L);
              return 1;
            })
        .when(tradeReservationMapper)
        .insertSystemMessage(any(NewSystemMessageCommand.class));
    when(tradeReservationMapper.advanceConversationLastMessage(eq(401L), eq(13L), any()))
        .thenReturn(1);

    mockMvc
        .perform(
            post("/api/v1/trade-reservations/211/complete")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok")))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.data.reservation.id").value("211"))
        .andExpect(jsonPath("$.data.reservation.status").value("COMPLETED"))
        .andExpect(jsonPath("$.data.reservation.ended_at", matchesPattern(UTC_MICROS_REGEX)))
        .andExpect(jsonPath("$.data.post_status").value("COMPLETED"))
        .andExpect(jsonPath("$.data.system_message.id").value("512"))
        .andExpect(jsonPath("$.data.system_message.body").value("거래가 완료되었습니다."))
        .andExpect(jsonPath("$.data.system_message.system_event").value("COMPLETED"));
  }

  @Test
  void returns409OnCancelCompletedAndCompleteCancelled() throws Exception {
    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");
    when(tradeReservationMapper.findPostIdByReservationId(211L)).thenReturn(Optional.of(101L));
    when(tradePostMapper.lockTradePostById(101L))
        .thenReturn(Optional.of(postLock(101L, 7L, TradeStatus.COMPLETED)));
    when(tradeReservationMapper.lockReservationsByPostId(101L))
        .thenReturn(
            List.of(
                new TradeReservationRow(211L, 101L, 8L, TradeReservationStatus.COMPLETED, T1, T1)));
    when(tradeReservationMapper.lockConversationByPostAndRequester(101L, 8L))
        .thenReturn(Optional.of(new ConversationLockRow(401L, 101L, 8L, 13L, T1)));

    mockMvc
        .perform(
            post("/api/v1/trade-reservations/211/cancel")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("RESERVATION_ALREADY_COMPLETED"))
        .andExpect(jsonPath("$.error.action").value("RELOAD"));

    when(tradeReservationMapper.findPostIdByReservationId(212L)).thenReturn(Optional.of(102L));
    when(tradePostMapper.lockTradePostById(102L))
        .thenReturn(Optional.of(postLock(102L, 7L, TradeStatus.AVAILABLE)));
    when(tradeReservationMapper.lockReservationsByPostId(102L))
        .thenReturn(
            List.of(
                new TradeReservationRow(212L, 102L, 8L, TradeReservationStatus.CANCELLED, T1, T1)));
    when(tradeReservationMapper.lockConversationByPostAndRequester(102L, 8L))
        .thenReturn(Optional.of(new ConversationLockRow(402L, 102L, 8L, 13L, T1)));

    mockMvc
        .perform(
            post("/api/v1/trade-reservations/212/complete")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("RESERVATION_CANCELLED"))
        .andExpect(jsonPath("$.error.action").value("RELOAD"));
  }

  @Test
  void rejectsMalformedReservationIdAndAuthFailuresOnCancelAndComplete() throws Exception {
    mockMvc
        .perform(post("/api/v1/trade-reservations/211/complete").header("Origin", ORIGIN))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    stubMemberAuth(20L, "SELLER", "seller-tok", "csrf-seller");
    mockMvc
        .perform(
            post("/api/v1/trade-reservations/211/cancel")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-seller")
                .cookie(new Cookie("wm_auth", "seller-tok"), new Cookie("wm_csrf", "csrf-seller")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    stubMemberAuth(7L, "MEMBER", "member-tok", "csrf-tok");
    mockMvc
        .perform(
            post("/api/v1/trade-reservations/abc/cancel")
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-tok")
                .cookie(new Cookie("wm_auth", "member-tok"), new Cookie("wm_csrf", "csrf-tok")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("reservation_id"));
  }

  private void stubMemberAuth(long memberId, String role, String authToken, String csrfToken) {
    when(memberJwtService.verify(authToken)).thenReturn(memberId);
    when(memberRoleMapper.findCurrentRole(memberId)).thenReturn(Optional.of(role));
    when(signedCsrfService.verify(authToken, csrfToken, csrfToken)).thenReturn(true);
  }

  private TradePostLockRow postLock(long postId, long authorId, TradeStatus status) {
    return new TradePostLockRow(
        postId,
        authorId,
        11L,
        1101L,
        TradeType.USED,
        "원목 블록",
        "상태 좋아요",
        10000L,
        "강남역",
        status,
        null);
  }
}
