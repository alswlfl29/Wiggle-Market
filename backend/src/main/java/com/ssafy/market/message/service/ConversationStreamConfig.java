package com.ssafy.market.message.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@Profile("!bootstrap")
public class ConversationStreamConfig {

  @Configuration
  @Profile("!bootstrap")
  @EnableScheduling
  @ConditionalOnProperty(
      prefix = "app.message.stream",
      name = "heartbeat-enabled",
      havingValue = "true",
      matchIfMissing = true)
  static class SchedulingConfiguration {}
}
