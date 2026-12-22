package com.ssafy.market.order.service;

import com.ssafy.market.order.domain.PaymentOperationRecoverySummary;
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
    prefix = "app.payment.recovery",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
@RequiredArgsConstructor
public class PaymentOperationRecoveryScheduler {

  private static final Logger log =
      LoggerFactory.getLogger(PaymentOperationRecoveryScheduler.class);

  private final PaymentOperationRecoveryService recoveryService;

  @Scheduled(
      initialDelayString = "${app.payment.recovery.initial-delay-ms:5000}",
      fixedDelayString = "${app.payment.recovery.fixed-delay-ms:5000}")
  public void recoverPendingOperations() {
    PaymentOperationRecoverySummary summary = recoveryService.recoverPendingOperations();
    if (summary.scannedOperations() > 0) {
      log.info(
          "Payment recovery batch finished: scanned={}, converged={}, deferred={}",
          summary.scannedOperations(),
          summary.convergedOperations(),
          summary.deferredOperations());
    }
  }
}
