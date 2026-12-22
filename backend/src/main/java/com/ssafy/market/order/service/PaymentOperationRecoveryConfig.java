package com.ssafy.market.order.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@Profile("!bootstrap")
@EnableConfigurationProperties(PaymentOperationRecoveryProperties.class)
public class PaymentOperationRecoveryConfig {

  @Configuration
  @Profile("!bootstrap")
  @EnableScheduling
  @ConditionalOnProperty(
      prefix = "app.payment.recovery",
      name = "enabled",
      havingValue = "true",
      matchIfMissing = true)
  static class RecoverySchedulingConfiguration {}
}
