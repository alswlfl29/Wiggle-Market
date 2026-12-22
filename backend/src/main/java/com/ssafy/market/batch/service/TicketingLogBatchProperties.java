package com.ssafy.market.batch.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.batch.ticketing-log")
public record TicketingLogBatchProperties(
    boolean enabled, long initialDelayMs, long fixedDelayMs, int batchSize, String outputDir) {

  public TicketingLogBatchProperties {
    if (batchSize <= 0) {
      batchSize = 200;
    }
    if (outputDir == null || outputDir.isBlank()) {
      outputDir = "./data/batch/ticketing-logs";
    }
  }
}
