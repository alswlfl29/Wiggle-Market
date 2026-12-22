package com.ssafy.market.message.dto.response;

import java.util.List;

public record MessageHistoryResponse(
    List<ConversationMessageResponse> items,
    boolean hasMore,
    String nextAfterSequence,
    String nextBeforeSequence,
    String lastSequence) {}
