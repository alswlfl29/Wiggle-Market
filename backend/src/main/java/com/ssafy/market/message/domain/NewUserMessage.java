package com.ssafy.market.message.domain;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

@Getter
@RequiredArgsConstructor
public class NewUserMessage {
  @Setter private Long id;
  private final long conversationId;
  private final long senderId;
  private final String clientRequestId;
  private final long sequenceNo;
  private final String body;
  private final LocalDateTime createdAt;
}
