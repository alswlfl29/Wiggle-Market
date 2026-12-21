package com.ssafy.market.message.dto.response;

public record ConversationMessageResponse(
    String id,
    String conversationId,
    String kind,
    ConversationMemberResponse sender,
    String sequenceNo,
    String body,
    String systemEvent,
    String createdAt) {}
