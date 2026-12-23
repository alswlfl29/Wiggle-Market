package com.ssafy.market.message.controller;

import com.ssafy.market.auth.security.AuthenticatedMember;
import com.ssafy.market.auth.security.MemberAuthInterceptor;
import com.ssafy.market.auth.security.MemberRole;
import com.ssafy.market.auth.security.RequireRole;
import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.message.dto.request.SaveSeenRequest;
import com.ssafy.market.message.dto.request.SendMessageRequest;
import com.ssafy.market.message.dto.response.ConversationMessageResponse;
import com.ssafy.market.message.dto.response.ConversationSeenResponse;
import com.ssafy.market.message.dto.response.MessageHistoryResponse;
import com.ssafy.market.message.service.ConversationStreamBroker;
import com.ssafy.market.message.service.ConversationStreamTarget;
import com.ssafy.market.message.service.MessageSendResult;
import com.ssafy.market.message.service.MessageService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@Profile("!bootstrap")
@RequireRole(MemberRole.MEMBER)
@RequiredArgsConstructor
@RequestMapping("/conversations/{conversationId}")
public class MessageController {
  private final MessageService service;
  private final ConversationStreamBroker streamBroker;

  @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter stream(
      @PathVariable String conversationId,
      HttpServletRequest request,
      HttpServletResponse response) {
    long memberId = memberId(request);
    ConversationStreamTarget target = service.prepareStream(memberId, conversationId);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.setContentType("text/event-stream;charset=UTF-8");
    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
    response.setHeader("X-Accel-Buffering", "no");
    return streamBroker.subscribe(target.conversationId(), memberId, target.lastSequence());
  }

  @GetMapping("/messages")
  public MessageHistoryResponse history(
      @PathVariable String conversationId,
      @RequestParam(name = "after_sequence", required = false) String after,
      @RequestParam(name = "before_sequence", required = false) String before,
      @RequestParam(name = "limit", required = false) String limit,
      HttpServletRequest request) {
    return service.history(memberId(request), conversationId, after, before, limit);
  }

  @PostMapping("/messages")
  public ResponseEntity<ConversationMessageResponse> send(
      @PathVariable String conversationId,
      @Valid @RequestBody SendMessageRequest body,
      HttpServletRequest request) {
    MessageSendResult result = service.send(memberId(request), conversationId, body);
    return ResponseEntity.status(result.created() ? 201 : 200).body(result.message());
  }

  @PutMapping("/seen")
  public ConversationSeenResponse saveSeen(
      @PathVariable String conversationId,
      @RequestBody SaveSeenRequest body,
      HttpServletRequest request) {
    return service.saveSeen(memberId(request), conversationId, body.seenSequence());
  }

  private long memberId(HttpServletRequest request) {
    if (request.getAttribute(MemberAuthInterceptor.MEMBER_ATTRIBUTE)
        instanceof AuthenticatedMember member) return member.id();
    throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
  }
}
