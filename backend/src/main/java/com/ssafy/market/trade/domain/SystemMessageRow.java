package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public record SystemMessageRow(
    long id,
    long conversationId,
    String kind,
    long sequenceNo,
    String body,
    String systemEvent,
    LocalDateTime createdAt) {}
