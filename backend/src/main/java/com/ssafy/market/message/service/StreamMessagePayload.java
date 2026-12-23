package com.ssafy.market.message.service;

import com.ssafy.market.common.web.ServerTime;
import com.ssafy.market.message.domain.MessageRecord;
import com.ssafy.market.message.dto.response.ConversationMemberResponse;
import com.ssafy.market.message.dto.response.ConversationMessageResponse;
import java.time.ZoneOffset;

public record StreamMessagePayload(
    long id,
    long conversationId,
    String kind,
    Long senderId,
    String senderNickname,
    long sequenceNo,
    String body,
    String systemEvent,
    String createdAt,
    String clientRequestId) {

  public static StreamMessagePayload from(MessageRecord message) {
    return new StreamMessagePayload(
        message.id(),
        message.conversationId(),
        message.kind(),
        message.senderId(),
        message.senderNickname(),
        message.sequenceNo(),
        message.body(),
        message.systemEvent(),
        ServerTime.format(message.createdAt().toInstant(ZoneOffset.UTC)),
        message.clientRequestId());
  }

  public static StreamMessagePayload system(
      long id,
      long conversationId,
      long sequenceNo,
      String body,
      String systemEvent,
      String createdAt) {
    return new StreamMessagePayload(
        id, conversationId, "SYSTEM", null, null, sequenceNo, body, systemEvent, createdAt, null);
  }

  public ConversationMessageResponse toResponseForViewer(long viewerId) {
    ConversationMemberResponse sender =
        senderId == null
            ? null
            : new ConversationMemberResponse(Long.toString(senderId), senderNickname);
    return new ConversationMessageResponse(
        Long.toString(id),
        Long.toString(conversationId),
        kind,
        sender,
        Long.toString(sequenceNo),
        body,
        systemEvent,
        createdAt,
        senderId != null && senderId == viewerId ? clientRequestId : null);
  }
}
