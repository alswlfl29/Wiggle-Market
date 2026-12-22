package com.ssafy.market.order.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@Profile("!bootstrap")
@EnableConfigurationProperties(OrderExpirationProperties.class)
public class OrderExpirationConfig {

  @Configuration
  @Profile("!bootstrap")
  @EnableScheduling
  @ConditionalOnProperty(
      prefix = "app.order.expiration",
      name = "enabled",
      havingValue = "true",
      matchIfMissing = true)
  static class SchedulingConfiguration {}
}
