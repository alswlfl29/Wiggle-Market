package com.ssafy.market.message.domain;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class NewConversation {
  private Long id;
  private final long postId;
  private final long requesterId;

  public NewConversation(long postId, long requesterId) {
    this.postId = postId;
    this.requesterId = requesterId;
  }
}
