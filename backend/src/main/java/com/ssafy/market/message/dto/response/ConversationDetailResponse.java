package com.ssafy.market.message.dto.response;

public record ConversationDetailResponse(
    String id,
    ConversationPostResponse post,
    ConversationMemberResponse otherMember,
    ConversationMessageResponse lastMessage,
    String lastMessageAt,
    int newMessageCount,
    String seenSequence,
    String lastSequence,
    boolean canSend,
    boolean canConfirm,
    boolean canCancel,
    boolean canComplete,
    ConversationReservationResponse reservation) {}
