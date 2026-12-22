package com.ssafy.market.batch.domain;

import java.time.LocalDateTime;

public record TicketingBatchRunRecord(
    Long jobExecutionId,
    String status,
    LocalDateTime startedAt,
    LocalDateTime finishedAt,
    int orderReservationsCollected,
    int ordersCollected,
    int paymentOperationsCollected,
    String errorType,
    String errorMessage) {

  public int totalCollected() {
    return orderReservationsCollected + ordersCollected + paymentOperationsCollected;
  }
}
