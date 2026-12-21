package com.ssafy.market.message.domain;

import java.time.LocalDateTime;

public record ConversationRecord(
    long id,
    long postId,
    long authorId,
    String authorNickname,
    long requesterId,
    String requesterNickname,
    String postTitle,
    String postTradeType,
    long postPrice,
    String postStatus,
    LocalDateTime postDeletedAt,
    Long repImageId,
    String repImagePurpose,
    String repImageMimeType,
    Long repImageByteSize,
    LocalDateTime repImageCreatedAt,
    long lastSequence,
    LocalDateTime lastMessageAt,
    long authorSeenSequence,
    long requesterSeenSequence,
    int newMessageCount,
    Long lastMessageId,
    String lastMessageKind,
    Long lastMessageSenderId,
    String lastMessageSenderNickname,
    Long lastMessageSequenceNo,
    String lastMessageBody,
    String lastMessageSystemEvent,
    LocalDateTime lastMessageCreatedAt) {}
