package com.ssafy.market.order.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.order.expiration")
public record OrderExpirationProperties(
    boolean enabled, long initialDelayMs, long fixedDelayMs, int batchSize) {

  public static final long DEFAULT_INITIAL_DELAY_MS = 10_000L;
  public static final long DEFAULT_FIXED_DELAY_MS = 10_000L;
  public static final int DEFAULT_BATCH_SIZE = 100;

  public OrderExpirationProperties {
    if (initialDelayMs < 0L) {
      initialDelayMs = DEFAULT_INITIAL_DELAY_MS;
    }
    if (fixedDelayMs <= 0L) {
      fixedDelayMs = DEFAULT_FIXED_DELAY_MS;
    }
    if (batchSize <= 0) {
      batchSize = DEFAULT_BATCH_SIZE;
    }
  }

  public static OrderExpirationProperties defaults() {
    return new OrderExpirationProperties(
        true, DEFAULT_INITIAL_DELAY_MS, DEFAULT_FIXED_DELAY_MS, DEFAULT_BATCH_SIZE);
  }
}
