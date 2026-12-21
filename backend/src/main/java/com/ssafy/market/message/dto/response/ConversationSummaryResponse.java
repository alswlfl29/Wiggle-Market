package com.ssafy.market.message.dto.response;

public record ConversationSummaryResponse(
    String id,
    ConversationPostResponse post,
    ConversationMemberResponse otherMember,
    ConversationMessageResponse lastMessage,
    String lastMessageAt,
    int newMessageCount) {}
