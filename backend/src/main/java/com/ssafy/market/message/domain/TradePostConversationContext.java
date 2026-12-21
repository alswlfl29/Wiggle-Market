package com.ssafy.market.message.domain;

import java.time.LocalDateTime;

public record TradePostConversationContext(
    long id, long authorId, String status, LocalDateTime deletedAt) {

  public boolean isDeleted() {
    return deletedAt != null;
  }

  public boolean isClosedForNewConversation() {
    return isDeleted() || "COMPLETED".equals(status);
  }
}
