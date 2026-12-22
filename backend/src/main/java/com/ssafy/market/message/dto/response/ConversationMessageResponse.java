package com.ssafy.market.message.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

public record ConversationMessageResponse(
    String id,
    String conversationId,
    String kind,
    ConversationMemberResponse sender,
    String sequenceNo,
    String body,
    String systemEvent,
    String createdAt,
    @JsonInclude(JsonInclude.Include.NON_NULL) String clientRequestId) {
  public ConversationMessageResponse(
      String id,
      String conversationId,
      String kind,
      ConversationMemberResponse sender,
      String sequenceNo,
      String body,
      String systemEvent,
      String createdAt) {
    this(id, conversationId, kind, sender, sequenceNo, body, systemEvent, createdAt, null);
  }
}
