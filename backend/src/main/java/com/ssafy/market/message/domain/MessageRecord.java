package com.ssafy.market.message.domain;

import java.time.LocalDateTime;

public record MessageRecord(
    long id,
    long conversationId,
    String kind,
    Long senderId,
    String senderNickname,
    String clientRequestId,
    long sequenceNo,
    String body,
    String systemEvent,
    LocalDateTime createdAt) {}
