package com.ssafy.market.trade.domain;

import java.time.LocalDateTime;

public record ConversationLockRow(
    long id, long postId, long requesterId, long lastSequence, LocalDateTime lastMessageAt) {}
