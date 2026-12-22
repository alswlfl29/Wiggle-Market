package com.ssafy.market.batch.service;

import com.ssafy.market.batch.domain.TicketingBatchRunRecord;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!bootstrap")
@ConditionalOnProperty(
    prefix = "app.batch.ticketing-log",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
@RequiredArgsConstructor
public class TicketingLogBatchScheduler {

  private static final Logger log = LoggerFactory.getLogger(TicketingLogBatchScheduler.class);

  private final TicketingLogBatchRunner runner;

  @Scheduled(
      initialDelayString = "${app.batch.ticketing-log.initial-delay-ms:60000}",
      fixedDelayString = "${app.batch.ticketing-log.fixed-delay-ms:300000}")
  public void collectTicketingLogs() {
    TicketingBatchRunRecord record = runner.runCollection();
    if (!"COMPLETED".equals(record.status())) {
      log.warn(
          "Ticketing log batch ended with status={}, errorType={}",
          record.status(),
          record.errorType());
      return;
    }
    if (record.totalCollected() > 0) {
      log.info(
          "Ticketing log batch completed: jobExecutionId={}, reservations={}, orders={}, paymentOps={}",
          record.jobExecutionId(),
          record.orderReservationsCollected(),
          record.ordersCollected(),
          record.paymentOperationsCollected());
    }
  }
}
