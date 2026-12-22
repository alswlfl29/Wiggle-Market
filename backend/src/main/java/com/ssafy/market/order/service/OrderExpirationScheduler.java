package com.ssafy.market.order.service;

import com.ssafy.market.order.domain.OrderExpirationSummary;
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
    prefix = "app.order.expiration",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
@RequiredArgsConstructor
public class OrderExpirationScheduler {

  private static final Logger log = LoggerFactory.getLogger(OrderExpirationScheduler.class);

  private final OrderExpirationService orderExpirationService;

  @Scheduled(
      initialDelayString = "${app.order.expiration.initial-delay-ms:10000}",
      fixedDelayString = "${app.order.expiration.fixed-delay-ms:10000}")
  public void expireAllocations() {
    OrderExpirationSummary summary = orderExpirationService.expireExpiredAllocations();
    if (summary.totalExpired() > 0) {
      log.info(
          "Expired allocations returned: reservations={}, orders={}",
          summary.expiredReservations(),
          summary.expiredOrders());
    }
  }
}
