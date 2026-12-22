package com.ssafy.market.order.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.payment.recovery")
public record PaymentOperationRecoveryProperties(
    boolean enabled,
    long initialDelayMs,
    long fixedDelayMs,
    int batchSize,
    long leaseSeconds,
    int baseCheckDelaySeconds,
    int maxCheckDelaySeconds) {

  public static final long DEFAULT_INITIAL_DELAY_MS = 5_000L;
  public static final long DEFAULT_FIXED_DELAY_MS = 5_000L;
  public static final int DEFAULT_BATCH_SIZE = 50;
  public static final long DEFAULT_LEASE_SECONDS = 30L;
  public static final int DEFAULT_BASE_CHECK_DELAY_SECONDS = 5;
  public static final int DEFAULT_MAX_CHECK_DELAY_SECONDS = 60;

  public PaymentOperationRecoveryProperties {
    if (initialDelayMs < 0L) {
      initialDelayMs = DEFAULT_INITIAL_DELAY_MS;
    }
    if (fixedDelayMs <= 0L) {
      fixedDelayMs = DEFAULT_FIXED_DELAY_MS;
    }
    if (batchSize <= 0) {
      batchSize = DEFAULT_BATCH_SIZE;
    }
    if (leaseSeconds <= 0L) {
      leaseSeconds = DEFAULT_LEASE_SECONDS;
    }
    if (baseCheckDelaySeconds <= 0) {
      baseCheckDelaySeconds = DEFAULT_BASE_CHECK_DELAY_SECONDS;
    }
    if (maxCheckDelaySeconds < baseCheckDelaySeconds) {
      maxCheckDelaySeconds = Math.max(DEFAULT_MAX_CHECK_DELAY_SECONDS, baseCheckDelaySeconds);
    }
  }

  public static PaymentOperationRecoveryProperties defaults() {
    return new PaymentOperationRecoveryProperties(
        true,
        DEFAULT_INITIAL_DELAY_MS,
        DEFAULT_FIXED_DELAY_MS,
        DEFAULT_BATCH_SIZE,
        DEFAULT_LEASE_SECONDS,
        DEFAULT_BASE_CHECK_DELAY_SECONDS,
        DEFAULT_MAX_CHECK_DELAY_SECONDS);
  }

  public int computeNextCheckDelaySeconds(int attemptCount) {
    int normalizedAttempt = Math.max(1, attemptCount);
    int shift = Math.min(normalizedAttempt - 1, 6);
    long candidate = (long) baseCheckDelaySeconds << shift;
    return (int) Math.min(maxCheckDelaySeconds, Math.max(baseCheckDelaySeconds, candidate));
  }
}
