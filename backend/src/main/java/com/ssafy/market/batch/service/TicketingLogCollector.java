package com.ssafy.market.batch.service;

import com.ssafy.market.batch.domain.OrderLogRow;
import com.ssafy.market.batch.domain.OrderReservationLogRow;
import com.ssafy.market.batch.domain.PaymentOperationLogRow;
import com.ssafy.market.batch.domain.TicketingLogCursor;
import com.ssafy.market.batch.domain.TicketingLogEntry;
import com.ssafy.market.batch.domain.TicketingLogSource;
import com.ssafy.market.batch.mapper.TicketingLogBatchMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class TicketingLogCollector {

  private final TicketingLogBatchMapper mapper;
  private final TicketingLogCheckpointStore checkpointStore;
  private final TicketingLogFileStore fileStore;
  private final int batchSize;
  private final Clock clock;

  public TicketingLogCollector(
      TicketingLogBatchMapper mapper,
      TicketingLogCheckpointStore checkpointStore,
      TicketingLogFileStore fileStore,
      int batchSize,
      Clock clock) {
    this.mapper = mapper;
    this.checkpointStore = checkpointStore;
    this.fileStore = fileStore;
    this.batchSize = batchSize > 0 ? batchSize : 200;
    this.clock = clock;
  }

  public int collect(TicketingLogSource source, Long jobExecutionId) {
    Map<TicketingLogSource, TicketingLogCursor> cursors = checkpointStore.load();
    TicketingLogCursor cursor = cursors.get(source);
    int totalCollected = 0;

    while (true) {
      LocalDateTime collectedAt = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
      LocalDate partitionDate = collectedAt.toLocalDate();
      List<TicketingLogEntry> entries = fetchNextBatch(source, cursor, jobExecutionId, collectedAt);
      if (entries.isEmpty()) {
        break;
      }

      fileStore.appendEntries(partitionDate, entries);

      TicketingLogEntry last = entries.get(entries.size() - 1);
      cursor = new TicketingLogCursor(last.recordUpdatedAt(), last.recordId());
      cursors.put(source, cursor);
      checkpointStore.save(cursors);

      totalCollected += entries.size();
      if (entries.size() < batchSize) {
        break;
      }
    }

    return totalCollected;
  }

  private List<TicketingLogEntry> fetchNextBatch(
      TicketingLogSource source,
      TicketingLogCursor cursor,
      Long jobExecutionId,
      LocalDateTime collectedAt) {
    LocalDateTime lastUpdatedAt = cursor != null ? cursor.lastUpdatedAt() : null;
    Long lastId = cursor != null ? cursor.lastId() : null;

    return switch (source) {
      case ORDER_RESERVATIONS ->
          toReservationEntries(
              mapper.findOrderReservationLogs(lastUpdatedAt, lastId, batchSize),
              jobExecutionId,
              collectedAt);
      case ORDERS ->
          toOrderEntries(
              mapper.findOrderLogs(lastUpdatedAt, lastId, batchSize), jobExecutionId, collectedAt);
      case PAYMENT_OPERATIONS ->
          toPaymentOperationEntries(
              mapper.findPaymentOperationLogs(lastUpdatedAt, lastId, batchSize),
              jobExecutionId,
              collectedAt);
    };
  }

  private List<TicketingLogEntry> toReservationEntries(
      List<OrderReservationLogRow> rows, Long jobExecutionId, LocalDateTime collectedAt) {
    List<TicketingLogEntry> entries = new ArrayList<>(rows.size());
    for (OrderReservationLogRow row : rows) {
      Map<String, Object> payload = new LinkedHashMap<>();
      payload.put("sale_id", row.saleId());
      payload.put("quantity", row.quantity());
      payload.put("state", row.state());
      payload.put("expires_at", row.expiresAt());
      payload.put("consumed_at", row.consumedAt());
      payload.put("released_at", row.releasedAt());
      entries.add(
          new TicketingLogEntry(
              TicketingLogSource.ORDER_RESERVATIONS,
              row.id(),
              jobExecutionId,
              collectedAt,
              row.createdAt(),
              row.updatedAt(),
              payload));
    }
    return entries;
  }

  private List<TicketingLogEntry> toOrderEntries(
      List<OrderLogRow> rows, Long jobExecutionId, LocalDateTime collectedAt) {
    List<TicketingLogEntry> entries = new ArrayList<>(rows.size());
    for (OrderLogRow row : rows) {
      Map<String, Object> payload = new LinkedHashMap<>();
      payload.put("reservation_id", row.reservationId());
      payload.put("order_number", row.orderNumber());
      payload.put("sale_id", row.saleId());
      payload.put("unit_price", row.unitPrice());
      payload.put("quantity", row.quantity());
      payload.put("delivery_fee", row.deliveryFee());
      payload.put("total_amount", row.totalAmount());
      payload.put("status", row.status());
      payload.put("allocation_state", row.allocationState());
      payload.put("payment_provider", row.paymentProvider());
      payload.put("payment_status", row.paymentStatus());
      payload.put("cancel_origin", row.cancelOrigin());
      payload.put("expires_at", row.expiresAt());
      payload.put("paid_at", row.paidAt());
      payload.put("cancelled_at", row.cancelledAt());
      entries.add(
          new TicketingLogEntry(
              TicketingLogSource.ORDERS,
              row.id(),
              jobExecutionId,
              collectedAt,
              row.createdAt(),
              row.updatedAt(),
              payload));
    }
    return entries;
  }

  private List<TicketingLogEntry> toPaymentOperationEntries(
      List<PaymentOperationLogRow> rows, Long jobExecutionId, LocalDateTime collectedAt) {
    List<TicketingLogEntry> entries = new ArrayList<>(rows.size());
    for (PaymentOperationLogRow row : rows) {
      Map<String, Object> payload = new LinkedHashMap<>();
      payload.put("order_id", row.orderId());
      payload.put("kind", row.kind());
      payload.put("origin", row.origin());
      payload.put("status", row.status());
      payload.put("attempt_count", row.attemptCount());
      payload.put("provider_error_code", row.providerErrorCode());
      payload.put("next_check_at", row.nextCheckAt());
      payload.put("lease_until", row.leaseUntil());
      payload.put("finished_at", row.finishedAt());
      entries.add(
          new TicketingLogEntry(
              TicketingLogSource.PAYMENT_OPERATIONS,
              row.id(),
              jobExecutionId,
              collectedAt,
              row.createdAt(),
              row.updatedAt(),
              payload));
    }
    return entries;
  }
}
