package com.ssafy.market.message.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.ssafy.market.message.domain.ConversationRecord;
import com.ssafy.market.message.domain.NewConversation;
import com.ssafy.market.message.domain.TradePostConversationContext;
import com.ssafy.market.message.domain.TradeReservationSnapshot;
import com.ssafy.market.message.mapper.ConversationMapper;
import com.ssafy.market.message.service.ConversationService;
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

@WebMvcTest(controllers = ConversationController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  ConversationService.class
})
class ConversationControllerMockMvcTest {

  private static final String UTC_MICROS_REGEX =
      "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$";
  private static final String ORIGIN = "http://127.0.0.1:5173";
  private static final LocalDateTime T1 = LocalDateTime.of(2026, 12, 14, 1, 0, 0);

  @Autowired private MockMvc mockMvc;

  @MockitoBean private MemberJwtService memberJwtService;
  @MockitoBean private MemberRoleMapper memberRoleMapper;
  @MockitoBean private SignedCsrfService signedCsrfService;
  @MockitoBean private ConversationMapper conversationMapper;

  @Test
  void requiresMemberAuthenticationAndCsrfForConversationEndpoints() throws Exception {
    mockMvc
        .perform(get("/api/v1/me/conversations").param("perspective", "REQUESTER"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    when(memberJwtService.verify("seller-token")).thenReturn(50L);
    when(memberRoleMapper.findCurrentRole(50L)).thenReturn(Optional.of("SELLER"));
    mockMvc
        .perform(
            get("/api/v1/me/conversations")
                .param("perspective", "REQUESTER")
                .cookie(new Cookie("wm_auth", "seller-token")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    when(memberJwtService.verify("member-token")).thenReturn(8L);
    when(memberRoleMapper.findCurrentRole(8L)).thenReturn(Optional.of("MEMBER"));
    mockMvc
        .perform(
            post("/api/v1/trade-posts/101/conversations")
                .cookie(new Cookie("wm_auth", "member-token")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
  }

  @Test
  void createOrGetConversationReturns201WhenCreatedAnd200WhenReused() throws Exception {
    authenticateMember(8L, "tok-8", "csrf-8");

    when(conversationMapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new TradePostConversationContext(101L, 7L, "AVAILABLE", null)));
    when(conversationMapper.findConversationIdByPostAndRequester(101L, 8L))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(401L));
    doAnswer(
            inv -> {
              NewConversation nc = inv.getArgument(0);
              nc.setId(401L);
              return 1;
            })
        .when(conversationMapper)
        .insertConversation(any(NewConversation.class));
    when(conversationMapper.findConversationDetail(401L, 8L))
        .thenReturn(Optional.of(sampleRecord(401L, 101L, 7L, 8L, "AVAILABLE", null)));

    mockMvc
        .perform(
            post("/api/v1/trade-posts/101/conversations")
                .accept(MediaType.APPLICATION_JSON)
                .cookie(new Cookie("wm_auth", "tok-8"), new Cookie("wm_csrf", "csrf-8"))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-8"))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/conversations/401"))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.data.id").value("401"))
        .andExpect(jsonPath("$.data.post.id").value("101"))
        .andExpect(jsonPath("$.data.post.deleted").value(false))
        .andExpect(
            jsonPath("$.data.post.representative_image.content_url")
                .value("/api/v1/files/502/content"))
        .andExpect(jsonPath("$.data.other_member.id").value("7"))
        .andExpect(jsonPath("$.data.can_send").value(true))
        .andExpect(jsonPath("$.data.can_confirm").value(false))
        .andExpect(jsonPath("$.meta.request_id").isNotEmpty())
        .andExpect(jsonPath("$.meta.server_time").value(matchesPattern(UTC_MICROS_REGEX)));

    mockMvc
        .perform(
            post("/api/v1/trade-posts/101/conversations")
                .accept(MediaType.APPLICATION_JSON)
                .cookie(new Cookie("wm_auth", "tok-8"), new Cookie("wm_csrf", "csrf-8"))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-8"))
        .andExpect(status().isOk())
        .andExpect(header().doesNotExist("Location"))
        .andExpect(jsonPath("$.data.id").value("401"));
  }

  @Test
  void createOrGetConversationReturnsOwnPostTradeClosedAndInvalidInputErrors() throws Exception {
    authenticateMember(7L, "tok-7", "csrf-7");

    when(conversationMapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new TradePostConversationContext(101L, 7L, "AVAILABLE", null)));
    mockMvc
        .perform(
            post("/api/v1/trade-posts/101/conversations")
                .cookie(new Cookie("wm_auth", "tok-7"), new Cookie("wm_csrf", "csrf-7"))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-7"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error.code").value("OWN_POST"));

    when(conversationMapper.findTradePostContext(102L))
        .thenReturn(Optional.of(new TradePostConversationContext(102L, 9L, "COMPLETED", null)));
    when(conversationMapper.findConversationIdByPostAndRequester(102L, 7L))
        .thenReturn(Optional.empty());
    mockMvc
        .perform(
            post("/api/v1/trade-posts/102/conversations")
                .cookie(new Cookie("wm_auth", "tok-7"), new Cookie("wm_csrf", "csrf-7"))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-7"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("TRADE_CLOSED"));

    mockMvc
        .perform(
            post("/api/v1/trade-posts/invalid/conversations")
                .cookie(new Cookie("wm_auth", "tok-7"), new Cookie("wm_csrf", "csrf-7"))
                .header("Origin", ORIGIN)
                .header("X-CSRF-Token", "csrf-7"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("post_id"));
  }

  @Test
  void getMyConversationsReturnsPagedSummariesAndValidatesParams() throws Exception {
    authenticateMember(7L, "tok-7", "csrf-7");

    when(conversationMapper.findTradePostContext(101L))
        .thenReturn(Optional.of(new TradePostConversationContext(101L, 7L, "RESERVED", null)));
    when(conversationMapper.findConversationsByAuthor(7L, 101L, "%블록%", 21, 0))
        .thenReturn(List.of(sampleRecord(401L, 101L, 7L, 8L, "RESERVED", null)));

    mockMvc
        .perform(
            get("/api/v1/me/conversations")
                .param("perspective", "AUTHOR")
                .param("post_id", "101")
                .param("q", "블록")
                .param("page", "1")
                .param("size", "20")
                .cookie(new Cookie("wm_auth", "tok-7")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].id").value("401"))
        .andExpect(jsonPath("$.data.items[0].other_member.id").value("8"))
        .andExpect(jsonPath("$.data.items[0].new_message_count").value(1))
        .andExpect(jsonPath("$.data.page").value(1))
        .andExpect(jsonPath("$.data.size").value(20))
        .andExpect(jsonPath("$.data.has_next").value(false));

    mockMvc
        .perform(get("/api/v1/me/conversations").cookie(new Cookie("wm_auth", "tok-7")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.error.fields[0].field").value("perspective"));
  }

  @Test
  void getConversationDetailMasksOtherReservationAndHidesNonParticipantWith404() throws Exception {
    authenticateMember(9L, "tok-9", "csrf-9");

    when(conversationMapper.findConversationDetail(402L, 9L))
        .thenReturn(Optional.of(sampleRecord(402L, 101L, 7L, 9L, "RESERVED", null)));
    when(conversationMapper.findCurrentReservationByPostId(101L))
        .thenReturn(
            Optional.of(
                new TradeReservationSnapshot(211L, 101L, 8L, "비밀상대", "RESERVED", T1, null)));

    mockMvc
        .perform(get("/api/v1/conversations/402").cookie(new Cookie("wm_auth", "tok-9")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.id").value("402"))
        .andExpect(jsonPath("$.data.can_send").value(true))
        .andExpect(jsonPath("$.data.reservation.scope").value("OTHER"))
        .andExpect(jsonPath("$.data.reservation.status").value("RESERVED"))
        .andExpect(jsonPath("$.data.reservation.id").value(nullValue()))
        .andExpect(jsonPath("$.data.reservation.reserved_member").value(nullValue()));

    when(conversationMapper.findConversationDetail(401L, 9L))
        .thenReturn(Optional.of(sampleRecord(401L, 101L, 7L, 8L, "AVAILABLE", null)));
    mockMvc
        .perform(get("/api/v1/conversations/401").cookie(new Cookie("wm_auth", "tok-9")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
  }

  private void authenticateMember(long memberId, String token, String csrf) {
    when(memberJwtService.verify(token)).thenReturn(memberId);
    when(memberRoleMapper.findCurrentRole(memberId)).thenReturn(Optional.of("MEMBER"));
    when(signedCsrfService.verify(token, csrf, csrf)).thenReturn(true);
  }

  private ConversationRecord sampleRecord(
      long id,
      long postId,
      long authorId,
      long requesterId,
      String status,
      LocalDateTime deletedAt) {
    return new ConversationRecord(
        id,
        postId,
        authorId,
        "육아친구",
        requesterId,
        "블록사랑",
        "유아 원목 블록 판매합니다",
        "USED",
        30000L,
        status,
        deletedAt,
        502L,
        "TRADE_IMAGE",
        "image/jpeg",
        184320L,
        T1,
        12L,
        T1,
        10L,
        11L,
        1,
        511L,
        "USER",
        requesterId,
        "블록사랑",
        12L,
        "오늘 저녁 7시에 역삼역에서 거래 가능할까요?",
        null,
        T1);
  }
}
