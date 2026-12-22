package com.ssafy.market.message.domain;

import java.time.LocalDateTime;

public record MessageConversationState(
    long id,
    long requesterId,
    long lastSequence,
    long authorSeenSequence,
    long requesterSeenSequence,
    LocalDateTime lastMessageAt) {}
