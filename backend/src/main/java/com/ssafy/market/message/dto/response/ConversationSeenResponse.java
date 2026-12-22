package com.ssafy.market.message.dto.response;

public record ConversationSeenResponse(
    String conversationId, String seenSequence, long newMessageCount) {}
