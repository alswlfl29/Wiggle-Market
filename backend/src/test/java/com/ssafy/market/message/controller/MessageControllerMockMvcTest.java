package com.ssafy.market.message.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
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
import com.ssafy.market.message.domain.MessageConversationState;
import com.ssafy.market.message.domain.MessageRecord;
import com.ssafy.market.message.domain.NewUserMessage;
import com.ssafy.market.message.mapper.MessageMapper;
import com.ssafy.market.message.service.ConversationStreamBroker;
import com.ssafy.market.message.service.MessageService;
import jakarta.servlet.http.Cookie;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(controllers = MessageController.class)
@Import({
  WebCommonConfig.class,
  MemberAuthInterceptor.class,
  MemberAuthWebConfig.class,
  RequestTrackingFilter.class,
  ApiResponseWrappingAdvice.class,
  GlobalExceptionHandler.class,
  ConversationStreamBroker.class,
  MessageService.class
})
class MessageControllerMockMvcTest {
  private static final String PATH = "/api/v1/conversations/401";
  private static final String UUID = "0a7a2534-b628-47b8-9127-c012e53f20af";
  private static final LocalDateTime TIME = LocalDateTime.of(2026, 12, 14, 1, 0);
  private static final String REQUEST =
      "{\"client_request_id\":\"" + UUID + "\",\"body\":\"hello\"}";
  @Autowired private MockMvc mvc;
  @Autowired private ConversationStreamBroker streamBroker;
  @MockitoBean private MemberJwtService jwt;
  @MockitoBean private MemberRoleMapper roles;
  @MockitoBean private SignedCsrfService csrf;
  @MockitoBean private MessageMapper mapper;

  @AfterEach
  void tearDown() {
    streamBroker.shutdown();
  }

  @Test
  void requiresAuthenticationRoleAndCsrf() throws Exception {
    mvc.perform(get(PATH + "/messages")).andExpect(status().isUnauthorized());
    authenticate("SELLER");
    mvc.perform(get(PATH + "/messages").cookie(auth())).andExpect(status().isForbidden());
    authenticate("MEMBER");
    mvc.perform(
            post(PATH + "/messages")
                .cookie(auth())
                .contentType(MediaType.APPLICATION_JSON)
                .content(REQUEST))
        .andExpect(status().isForbidden());
    mvc.perform(
            put(PATH + "/seen")
                .cookie(auth())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"seen_sequence\":\"0\"}"))
        .andExpect(status().isForbidden());
    verifyNoInteractions(mapper);
  }

  @Test
  void sendReturns201Then200Then409ForChangedBody() throws Exception {
    authenticate("MEMBER");
    participant();
    var row = message(8L);
    when(mapper.findBySenderAndRequest(8, UUID))
        .thenReturn(Optional.empty(), Optional.of(row), Optional.of(row));
    when(mapper.insertMessage(any()))
        .thenAnswer(inv -> {
          inv.<NewUserMessage>getArgument(0).setId(511L);
          return 1;
        });
    when(mapper.advanceConversation(eq(401L), eq(12L), any())).thenReturn(1);
    when(mapper.findMessage(511)).thenReturn(Optional.of(row));
    mvc.perform(write(post(PATH + "/messages"), REQUEST))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.sequence_no").value("12"))
        .andExpect(jsonPath("$.data.client_request_id").value(UUID))
        .andExpect(jsonPath("$.meta.request_id").exists());
    mvc.perform(write(post(PATH + "/messages"), REQUEST)).andExpect(status().isOk());
    mvc.perform(write(post(PATH + "/messages"), REQUEST.replace("hello", "other")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error.code").value("IDEMPOTENCY_CONFLICT"))
        .andExpect(jsonPath("$.error.action").value("EDIT_INPUT"));
    verify(mapper, times(1)).insertMessage(any());
  }

  @Test
  void historyHidesOtherSendersUuidAndNeverWritesSeen() throws Exception {
    authenticate("MEMBER");
    participant();
    when(mapper.findMessages(401L, 0L, null, 51)).thenReturn(List.of(message(7L), message(8L)));
    mvc.perform(get(PATH + "/messages").cookie(auth()).param("after_sequence", "0"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].client_request_id").doesNotExist())
        .andExpect(jsonPath("$.data.items[1].client_request_id").value(UUID))
        .andExpect(jsonPath("$.data.next_after_sequence").value("12"))
        .andExpect(jsonPath("$.data.items[0].created_at").value("2026-12-14T01:00:00.000000Z"));
    verify(mapper, never()).saveSeen(anyLong(), anyBoolean(), anyLong());
  }

  @Test
  void seenKeepsCurrentValueForLateRequestAndRejectsFutureAndNumericValues() throws Exception {
    authenticate("MEMBER");
    participant();
    mvc.perform(write(put(PATH + "/seen"), "{\"seen_sequence\":\"0\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.seen_sequence").value("5"));
    for (String value : List.of("\"12\"", "12", "null", "\"-1\"")) {
      mvc.perform(write(put(PATH + "/seen"), "{\"seen_sequence\":" + value + "}"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.error.code").value("INVALID_CURSOR"));
    }
  }

  @Test
  void rejectsServerManagedFieldsAndNumericBody() throws Exception {
    authenticate("MEMBER");
    for (String field : List.of("kind", "sender", "system_event", "sequence_no")) {
      mvc.perform(
              write(
                  post(PATH + "/messages"),
                  REQUEST.substring(0, REQUEST.length() - 1) + ",\"" + field + "\":\"x\"}"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.error.code").value("UNKNOWN_FIELD"));
    }
    mvc.perform(write(post(PATH + "/messages"), REQUEST.replace("\"hello\"", "12")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    verifyNoInteractions(mapper);
  }

  @Test
  void rejectsInvalidCursorsAndHidesNonparticipantConversations() throws Exception {
    authenticate("MEMBER");
    mvc.perform(
            get(PATH + "/messages")
                .cookie(auth())
                .param("after_sequence", "0")
                .param("before_sequence", "1"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_CURSOR"));
    mvc.perform(get(PATH + "/messages").cookie(auth()).param("limit", "abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("INVALID_CURSOR"));
    mvc.perform(get(PATH + "/messages").cookie(auth())).andExpect(status().isNotFound());
    mvc.perform(write(post(PATH + "/messages"), REQUEST)).andExpect(status().isNotFound());
    mvc.perform(write(put(PATH + "/seen"), "{\"seen_sequence\":\"0\"}"))
        .andExpect(status().isNotFound());
  }

  @Test
  void streamSubscribesWithSseHeadersAndConnectedEvent() throws Exception {
    authenticate("MEMBER");
    when(mapper.findParticipantAuthorId(401, 8)).thenReturn(Optional.of(7L));
    when(mapper.findConversation(401))
        .thenReturn(Optional.of(new MessageConversationState(401, 8, 12, 0, 5, TIME)));

    MvcResult result =
        mvc.perform(get(PATH + "/stream").cookie(auth()).accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(status().isOk())
            .andExpect(request().asyncStarted())
            .andExpect(header().string("Cache-Control", "no-cache"))
            .andExpect(header().string("X-Accel-Buffering", "no"))
            .andReturn();

    assertThat(result.getResponse().getContentType())
        .contains("text/event-stream")
        .containsIgnoringCase("UTF-8");

    streamBroker.shutdown();
    mvc.perform(asyncDispatch(result)).andExpect(status().isOk());

    String body = result.getResponse().getContentAsString();
    assertThat(body)
        .contains("event:connected")
        .contains("\"conversation_id\":\"401\"")
        .contains("\"last_sequence\":\"12\"")
        .contains("\"server_time\"");
  }

  @Test
  void streamReturnsJsonApiErrorResponsesWhenAcceptingEventStream() throws Exception {
    mvc.perform(get(PATH + "/stream").accept(MediaType.TEXT_EVENT_STREAM))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

    when(jwt.verify("expired")).thenThrow(new InvalidMemberTokenException(true));
    mvc.perform(
            get(PATH + "/stream")
                .cookie(new Cookie("wm_auth", "expired"))
                .accept(MediaType.TEXT_EVENT_STREAM))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.error.code").value("TOKEN_EXPIRED"));

    authenticate("SELLER");
    mvc.perform(get(PATH + "/stream").cookie(auth()).accept(MediaType.TEXT_EVENT_STREAM))
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

    authenticate("MEMBER");
    mvc.perform(get(PATH + "/stream").cookie(auth()).accept(MediaType.TEXT_EVENT_STREAM))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));

    mvc.perform(
            get("/api/v1/conversations/abc/stream")
                .cookie(auth())
                .accept(MediaType.TEXT_EVENT_STREAM))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
  }

  @Test
  void streamDeliversPublishedMessageWithViewerSpecificClientRequestId() throws Exception {
    authenticate("MEMBER");
    when(jwt.verify("token-other")).thenReturn(7L);
    when(roles.findCurrentRole(7L)).thenReturn(Optional.of("MEMBER"));
    when(mapper.findParticipantAuthorId(401, 8)).thenReturn(Optional.of(7L));
    when(mapper.findParticipantAuthorId(401, 7)).thenReturn(Optional.of(7L));
    var state = new MessageConversationState(401, 8, 12, 0, 5, TIME);
    when(mapper.findConversation(401)).thenReturn(Optional.of(state));
    when(mapper.lockConversation(401)).thenReturn(Optional.of(state));

    MvcResult senderStream =
        mvc.perform(get(PATH + "/stream").cookie(auth()).accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(status().isOk())
            .andExpect(request().asyncStarted())
            .andReturn();

    MvcResult otherStream =
        mvc.perform(
                get(PATH + "/stream")
                    .cookie(new Cookie("wm_auth", "token-other"))
                    .accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(status().isOk())
            .andExpect(request().asyncStarted())
            .andReturn();

    var saved = new MessageRecord(512, 401, "USER", 8L, "sender", UUID, 13, "hello", null, TIME);
    when(mapper.findBySenderAndRequest(8, UUID)).thenReturn(Optional.empty());
    when(mapper.insertMessage(any()))
        .thenAnswer(inv -> {
          inv.<NewUserMessage>getArgument(0).setId(512L);
          return 1;
        });
    when(mapper.advanceConversation(eq(401L), eq(13L), any())).thenReturn(1);
    when(mapper.findMessage(512)).thenReturn(Optional.of(saved));

    mvc.perform(write(post(PATH + "/messages"), REQUEST))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.sequence_no").value("13"));

    streamBroker.shutdown();
    mvc.perform(asyncDispatch(senderStream)).andExpect(status().isOk());
    mvc.perform(asyncDispatch(otherStream)).andExpect(status().isOk());

    String senderBody = senderStream.getResponse().getContentAsString();
    assertThat(senderBody)
        .contains("id:13")
        .contains("event:message")
        .contains("\"sequence_no\":\"13\"")
        .contains("\"client_request_id\":\"" + UUID + "\"");

    String otherBody = otherStream.getResponse().getContentAsString();
    assertThat(otherBody)
        .contains("id:13")
        .contains("event:message")
        .contains("\"sequence_no\":\"13\"")
        .doesNotContain("client_request_id")
        .doesNotContain(UUID);
  }

  private void authenticate(String role) {
    when(jwt.verify("token")).thenReturn(8L);
    when(roles.findCurrentRole(8L)).thenReturn(Optional.of(role));
    when(csrf.verify("token", "csrf", "csrf")).thenReturn(true);
  }

  private void participant() {
    when(mapper.findParticipantAuthorId(401, 8)).thenReturn(Optional.of(7L));
    var state = new MessageConversationState(401, 8, 11, 0, 5, TIME);
    when(mapper.findConversation(401)).thenReturn(Optional.of(state));
    when(mapper.lockConversation(401)).thenReturn(Optional.of(state));
  }

  private MessageRecord message(Long sender) {
    return new MessageRecord(511, 401, "USER", sender, "sender", UUID, 12, "hello", null, TIME);
  }

  private Cookie auth() {
    return new Cookie("wm_auth", "token");
  }

  private MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder builder, String body) {
    return builder
        .cookie(auth(), new Cookie("wm_csrf", "csrf"))
        .header("Origin", "http://127.0.0.1:5173")
        .header("X-CSRF-Token", "csrf")
        .contentType(MediaType.APPLICATION_JSON)
        .content(body);
  }
}
