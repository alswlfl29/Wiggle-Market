package com.ssafy.market.message.service;

import com.ssafy.market.common.error.ApiException;
import com.ssafy.market.common.error.CommonErrorCode;
import com.ssafy.market.common.error.ErrorAction;
import com.ssafy.market.common.error.FieldErrorItem;
import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.message.domain.MessageConversationState;
import com.ssafy.market.message.domain.MessageRecord;
import com.ssafy.market.message.domain.NewUserMessage;
import com.ssafy.market.message.dto.request.SendMessageRequest;
import com.ssafy.market.message.dto.response.ConversationMemberResponse;
import com.ssafy.market.message.dto.response.ConversationMessageResponse;
import com.ssafy.market.message.dto.response.ConversationSeenResponse;
import com.ssafy.market.message.dto.response.MessageHistoryResponse;
import com.ssafy.market.message.mapper.MessageMapper;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
@Profile("!bootstrap")
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MessageService {
  private final MessageMapper mapper;
  private final ConversationStreamPublisher streamPublisher;

  @Transactional(readOnly = true)
  public ConversationStreamTarget prepareStream(long memberId, String rawId) {
    long id = parseId(rawId);
    try {
      requireParticipant(id, memberId);
      MessageConversationState state =
          mapper.findConversation(id).orElseThrow(MessageService::notFound);
      return new ConversationStreamTarget(id, state.lastSequence());
    } catch (DataAccessException ex) {
      throw unavailable();
    }
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public MessageHistoryResponse history(
      long memberId, String rawId, String rawAfter, String rawBefore, String rawLimit) {
    long id = parseId(rawId);
    Long after = rawAfter == null ? null : parseSequence(rawAfter, false);
    Long before = rawBefore == null ? null : parseSequence(rawBefore, true);
    if (after != null && before != null) throw new ApiException(CommonErrorCode.INVALID_CURSOR);
    int limit = parseLimit(rawLimit);
    try {
      requireParticipant(id, memberId);
      MessageConversationState state =
          mapper.findConversation(id).orElseThrow(MessageService::notFound);
      List<MessageRecord> fetched = mapper.findMessages(id, after, before, limit + 1);
      boolean hasMore = fetched.size() > limit;
      List<MessageRecord> page =
          new ArrayList<>(fetched.subList(0, Math.min(limit, fetched.size())));
      if (after == null) Collections.reverse(page);
      String nextAfter =
          page.isEmpty()
              ? (after == null ? null : after.toString())
              : Long.toString(page.getLast().sequenceNo());
      String nextBefore = page.isEmpty() ? null : Long.toString(page.getFirst().sequenceNo());
      return new MessageHistoryResponse(
          page.stream().map(m -> response(m, memberId)).toList(),
          hasMore,
          nextAfter,
          nextBefore,
          Long.toString(state.lastSequence()));
    } catch (DataAccessException ex) {
      throw unavailable();
    }
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public MessageSendResult send(long memberId, String rawId, SendMessageRequest request) {
    long id = parseId(rawId);
    String uuid = normalizeUuid(text(request.clientRequestId(), "client_request_id"));
    String body = normalizeBody(text(request.body(), "body"));
    try {
      requireParticipant(id, memberId);
      MessageConversationState state =
          mapper.lockConversation(id).orElseThrow(MessageService::notFound);
      Optional<MessageRecord> existing = mapper.findBySenderAndRequest(memberId, uuid);
      if (existing.isPresent()) return replay(existing.get(), id, body, memberId);
      if (state.lastSequence() == Long.MAX_VALUE) throw unavailable();
      long sequence = state.lastSequence() + 1;
      LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
      if (state.lastMessageAt() != null && now.isBefore(state.lastMessageAt()))
        now = state.lastMessageAt();
      NewUserMessage message = new NewUserMessage(id, memberId, uuid, sequence, body, now);
      try {
        mapper.insertMessage(message);
      } catch (DuplicateKeyException ex) {
        // The sender UUID is global: another conversation may have won the unique-key race.
        MessageRecord raced =
            mapper.findBySenderAndRequest(memberId, uuid).orElseThrow(MessageService::unavailable);
        return replay(raced, id, body, memberId);
      }
      if (mapper.advanceConversation(id, sequence, now) != 1) throw unavailable();
      MessageRecord saved =
          mapper.findMessage(message.getId()).orElseThrow(MessageService::unavailable);
      streamPublisher.publishAfterCommit(StreamMessagePayload.from(saved));
      return new MessageSendResult(response(saved, memberId), true);
    } catch (DataAccessException ex) {
      throw unavailable();
    }
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ConversationSeenResponse saveSeen(long memberId, String rawId, JsonNode rawSequence) {
    long id = parseId(rawId);
    long sequence =
        parseSequence(
            rawSequence != null && rawSequence.isString() ? rawSequence.stringValue() : null,
            false);
    try {
      long authorId = requireParticipant(id, memberId);
      MessageConversationState state =
          mapper.lockConversation(id).orElseThrow(MessageService::notFound);
      if (sequence > state.lastSequence()) throw new ApiException(CommonErrorCode.INVALID_CURSOR);
      boolean isAuthor = authorId == memberId;
      long current = isAuthor ? state.authorSeenSequence() : state.requesterSeenSequence();
      long seen = Math.max(current, sequence);
      if (seen > current && mapper.saveSeen(id, isAuthor, seen) != 1) throw unavailable();
      return new ConversationSeenResponse(
          Long.toString(id), Long.toString(seen), mapper.countNewMessages(id, memberId, seen));
    } catch (DataAccessException ex) {
      throw unavailable();
    }
  }

  private long requireParticipant(long id, long memberId) {
    return mapper.findParticipantAuthorId(id, memberId).orElseThrow(MessageService::notFound);
  }

  private MessageSendResult replay(MessageRecord existing, long id, String body, long memberId) {
    if (existing.conversationId() != id || !existing.body().equals(body)) {
      throw new ApiException(
          CommonErrorCode.IDEMPOTENCY_CONFLICT,
          "같은 요청 ID로 다른 쪽지를 전송할 수 없습니다.",
          List.of(),
          ErrorAction.EDIT_INPUT,
          Map.of());
    }
    return new MessageSendResult(response(existing, memberId), false);
  }

  private ConversationMessageResponse response(MessageRecord message, long viewerId) {
    ConversationMemberResponse sender =
        message.senderId() == null
            ? null
            : new ConversationMemberResponse(
                Long.toString(message.senderId()), message.senderNickname());
    return new ConversationMessageResponse(
        Long.toString(message.id()),
        Long.toString(message.conversationId()),
        message.kind(),
        sender,
        Long.toString(message.sequenceNo()),
        message.body(),
        message.systemEvent(),
        ServerTime.format(message.createdAt().toInstant(ZoneOffset.UTC)),
        message.senderId() != null && message.senderId() == viewerId
            ? message.clientRequestId()
            : null);
  }

  private long parseId(String raw) {
    if (raw == null || !raw.matches("[1-9][0-9]*")) throw invalidInput("conversation_id");
    try {
      return Long.parseLong(raw);
    } catch (NumberFormatException ex) {
      throw invalidInput("conversation_id");
    }
  }

  private long parseSequence(String raw, boolean positive) {
    if (raw == null || !raw.matches(positive ? "[1-9][0-9]*" : "0|[1-9][0-9]*"))
      throw new ApiException(CommonErrorCode.INVALID_CURSOR);
    try {
      return Long.parseLong(raw);
    } catch (NumberFormatException ex) {
      throw new ApiException(CommonErrorCode.INVALID_CURSOR);
    }
  }

  private int parseLimit(String raw) {
    if (raw == null) return 50;
    long limit = parseSequence(raw, true);
    if (limit > 100) throw new ApiException(CommonErrorCode.INVALID_CURSOR);
    return (int) limit;
  }

  private String text(JsonNode node, String field) {
    if (node == null || !node.isString()) throw invalidInput(field);
    return node.stringValue();
  }

  private String normalizeUuid(String raw) {
    if (raw == null
        || !raw.matches(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
      throw invalidInput("client_request_id");
    return raw.toLowerCase(Locale.ROOT);
  }

  private String normalizeBody(String raw) {
    if (raw == null) throw invalidInput("body");
    String body = raw.trim();
    if (body.isBlank() || body.codePointCount(0, body.length()) > 65536) throw invalidInput("body");
    return body;
  }

  private static ApiException invalidInput(String field) {
    return new ApiException(
        CommonErrorCode.INVALID_INPUT,
        CommonErrorCode.INVALID_INPUT.defaultMessage(),
        List.of(new FieldErrorItem(field, "INVALID_VALUE", "입력값을 확인해 주세요.")));
  }

  private static ApiException notFound() {
    return new ApiException(CommonErrorCode.RESOURCE_NOT_FOUND);
  }

  private static ApiException unavailable() {
    return new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
  }
}
