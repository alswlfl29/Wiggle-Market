package com.ssafy.market.message.service;

public interface ConversationStreamPublisher {
  void publishAfterCommit(StreamMessagePayload payload);
}
