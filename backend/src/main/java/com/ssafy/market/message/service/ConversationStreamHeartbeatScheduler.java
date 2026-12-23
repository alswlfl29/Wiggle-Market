package com.ssafy.market.message.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!bootstrap")
@ConditionalOnProperty(
    prefix = "app.message.stream",
    name = "heartbeat-enabled",
    havingValue = "true",
    matchIfMissing = true)
@RequiredArgsConstructor
public class ConversationStreamHeartbeatScheduler {
  private final ConversationStreamBroker broker;

  @Scheduled(
      initialDelayString = "${app.message.stream.heartbeat-interval-ms:20000}",
      fixedDelayString = "${app.message.stream.heartbeat-interval-ms:20000}")
  public void sendHeartbeats() {
    broker.sendHeartbeats();
  }
}
