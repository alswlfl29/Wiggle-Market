package com.ssafy.market.message.dto.response;

public record ConversationStreamConnectedEvent(
    String conversationId, String lastSequence, String serverTime) {}
