package com.ssafy.market.batch.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.market.batch.domain.OrderLogRow;
import com.ssafy.market.batch.domain.OrderReservationLogRow;
import com.ssafy.market.batch.domain.PaymentOperationLogRow;
import com.ssafy.market.batch.domain.TicketingBatchRunRecord;
import com.ssafy.market.batch.mapper.TicketingLogBatchMapper;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

class TicketingLogBatchTest {

  private static final List<String> FORBIDDEN_SENSITIVE_FIELDS =
      List.of(
          "payment_key",
          "recipient_name_enc",
          "phone_enc",
          "postal_code",
          "road_address_enc",
          "detail_address_enc",
          "delivery_request_enc",
          "buyer_id",
          "client_request_id",
          "request_id",
          "idempotency_key",
          "access_token",
          "secret_key");

  @TempDir Path tempDir;

  @Test
  void collectsAllSourcesWithoutSensitiveFieldsAndAvoidsDuplicateCollection() throws Exception {
    FakeTicketingLogMapper mapper = new FakeTicketingLogMapper();
    mapper.reservations.add(
        new OrderReservationLogRow(
            1L,
            10L,
            2,
            "CONSUMED",
            LocalDateTime.of(2026, 12, 23, 1, 30),
            LocalDateTime.of(2026, 12, 23, 1, 5),
            null,
            LocalDateTime.of(2026, 12, 23, 1, 0),
            LocalDateTime.of(2026, 12, 23, 1, 5)));
    mapper.orders.add(
        new OrderLogRow(
            100L,
            1L,
            "ORD-20261223-0001",
            10L,
            BigDecimal.valueOf(15000),
            2,
            BigDecimal.valueOf(3000),
            BigDecimal.valueOf(33000),
            "PAID",
            "SOLD",
            "TOSS_TEST",
            "SUCCEEDED",
            null,
            LocalDateTime.of(2026, 12, 23, 1, 30),
            LocalDateTime.of(2026, 12, 23, 1, 6),
            null,
            LocalDateTime.of(2026, 12, 23, 1, 5),
            LocalDateTime.of(2026, 12, 23, 1, 6)));
    mapper.paymentOperations.add(
        new PaymentOperationLogRow(
            200L,
            100L,
            "APPROVE",
            "BUYER",
            "SUCCEEDED",
            1,
            null,
            null,
            null,
            LocalDateTime.of(2026, 12, 23, 1, 6),
            LocalDateTime.of(2026, 12, 23, 1, 5),
            LocalDateTime.of(2026, 12, 23, 1, 6)));

    TicketingLogBatchRunner runner = createRunner(mapper, 50);

    TicketingBatchRunRecord first = runner.runCollection();
    assertThat(first.status()).isEqualTo("COMPLETED");
    assertThat(first.orderReservationsCollected()).isEqualTo(1);
    assertThat(first.ordersCollected()).isEqualTo(1);
    assertThat(first.paymentOperationsCollected()).isEqualTo(1);
    assertThat(first.errorType()).isNull();

    Path logFile = tempDir.resolve("ticketing-logs-2026-12-23.jsonl");
    assertThat(logFile).exists();
    List<String> lines = Files.readAllLines(logFile);
    assertThat(lines).hasSize(3);

    String allContent = String.join("\n", lines);
    for (String forbidden : FORBIDDEN_SENSITIVE_FIELDS) {
      assertThat(allContent).doesNotContain("\"" + forbidden + "\"");
    }

    // Re-running with no new rows must not duplicate records
    TicketingBatchRunRecord duplicate = runner.runCollection();
    assertThat(duplicate.status()).isEqualTo("COMPLETED");
    assertThat(duplicate.totalCollected()).isZero();
    assertThat(Files.readAllLines(logFile)).hasSize(3);

    // Run history records both runs
    Path runHistoryFile = tempDir.resolve("batch-runs.jsonl");
    assertThat(Files.readAllLines(runHistoryFile)).hasSize(2);
  }

  @Test
  void exposesFailureAndRecoversCleanlyOnRestartWithoutDuplicatingPriorStep() throws Exception {
    FakeTicketingLogMapper mapper = new FakeTicketingLogMapper();
    mapper.reservations.add(
        new OrderReservationLogRow(
            1L,
            10L,
            1,
            "HELD",
            LocalDateTime.of(2026, 12, 23, 1, 30),
            null,
            null,
            LocalDateTime.of(2026, 12, 23, 1, 0),
            LocalDateTime.of(2026, 12, 23, 1, 0)));
    mapper.orders.add(
        new OrderLogRow(
            100L,
            1L,
            "ORD-20261223-0002",
            10L,
            BigDecimal.valueOf(10000),
            1,
            BigDecimal.ZERO,
            BigDecimal.valueOf(10000),
            "PAYMENT_PENDING",
            "HELD",
            "TOSS_TEST",
            "APPROVAL_UNKNOWN",
            null,
            LocalDateTime.of(2026, 12, 23, 1, 30),
            null,
            null,
            LocalDateTime.of(2026, 12, 23, 1, 1),
            LocalDateTime.of(2026, 12, 23, 1, 2)));
    mapper.paymentOperations.add(
        new PaymentOperationLogRow(
            200L,
            100L,
            "APPROVE",
            "BUYER",
            "UNKNOWN",
            2,
            "PROVIDER_TIMEOUT",
            LocalDateTime.of(2026, 12, 23, 1, 3),
            null,
            null,
            LocalDateTime.of(2026, 12, 23, 1, 1),
            LocalDateTime.of(2026, 12, 23, 1, 2)));

    mapper.failOrdersQuery.set(true);
    TicketingLogBatchRunner runner = createRunner(mapper, 50);

    TicketingBatchRunRecord failed = runner.runCollection();
    assertThat(failed.status()).isEqualTo("FAILED");
    assertThat(failed.orderReservationsCollected()).isEqualTo(1);
    assertThat(failed.ordersCollected()).isZero();
    assertThat(failed.paymentOperationsCollected()).isZero();
    assertThat(failed.errorType()).isEqualTo("IllegalStateException");
    assertThat(failed.errorMessage()).contains("Simulated orders DB failure");

    Path logFile = tempDir.resolve("ticketing-logs-2026-12-23.jsonl");
    assertThat(Files.readAllLines(logFile)).hasSize(1);

    // Recover failure and restart: reservations are not duplicated, orders & paymentOps succeed
    mapper.failOrdersQuery.set(false);
    TicketingBatchRunRecord restarted = runner.runCollection();
    assertThat(restarted.status()).isEqualTo("COMPLETED");
    assertThat(restarted.orderReservationsCollected()).isZero();
    assertThat(restarted.ordersCollected()).isEqualTo(1);
    assertThat(restarted.paymentOperationsCollected()).isEqualTo(1);
    assertThat(restarted.errorType()).isNull();
    assertThat(Files.readAllLines(logFile)).hasSize(3);
  }

  @Test
  void skipsOverlappingConcurrentExecution() throws Exception {
    CountDownLatch entered = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    FakeTicketingLogMapper mapper = new FakeTicketingLogMapper();
    mapper.onReservationQuery =
        () -> {
          entered.countDown();
          try {
            release.await(5, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        };

    TicketingLogBatchRunner runner = createRunner(mapper, 50);
    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      Future<TicketingBatchRunRecord> firstFuture = executor.submit(runner::runCollection);
      assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

      TicketingBatchRunRecord overlapping = runner.runCollection();
      assertThat(overlapping.status()).isEqualTo("SKIPPED_ALREADY_RUNNING");

      release.countDown();
      TicketingBatchRunRecord first = firstFuture.get(5, TimeUnit.SECONDS);
      assertThat(first.status()).isEqualTo("COMPLETED");
    } finally {
      executor.shutdownNow();
    }
  }

  private TicketingLogBatchRunner createRunner(TicketingLogBatchMapper mapper, int batchSize)
      throws Exception {
    JsonMapper jsonMapper =
        JsonMapper.builder().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();
    TicketingLogCheckpointStore checkpointStore =
        new TicketingLogCheckpointStore(tempDir, jsonMapper);
    TicketingLogFileStore fileStore = new TicketingLogFileStore(tempDir, jsonMapper);

    AtomicLong epochMillis = new AtomicLong(Instant.parse("2026-12-23T01:10:00Z").toEpochMilli());
    Clock tickingClock =
        new Clock() {
          @Override
          public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
          }

          @Override
          public Clock withZone(java.time.ZoneId zone) {
            return this;
          }

          @Override
          public Instant instant() {
            return Instant.ofEpochMilli(epochMillis.getAndAdd(1000L));
          }
        };

    TicketingLogCollector collector =
        new TicketingLogCollector(mapper, checkpointStore, fileStore, batchSize, tickingClock);
    TicketingLogBatchConfig config = new TicketingLogBatchConfig();
    JobRepository jobRepository = config.ticketingBatchJobRepository();
    PlatformTransactionManager transactionManager = config.ticketingBatchTransactionManager();
    JobOperator jobOperator = config.ticketingBatchJobOperator(jobRepository);
    Step reservationsStep =
        config.collectOrderReservationsStep(jobRepository, transactionManager, collector);
    Step ordersStep = config.collectOrdersStep(jobRepository, transactionManager, collector);
    Step paymentOpsStep =
        config.collectPaymentOperationsStep(jobRepository, transactionManager, collector);
    Job job =
        config.ticketingLogCollectionJob(
            jobRepository, reservationsStep, ordersStep, paymentOpsStep);
    return new TicketingLogBatchRunner(jobOperator, job, fileStore, tickingClock);
  }

  private static class FakeTicketingLogMapper implements TicketingLogBatchMapper {
    final List<OrderReservationLogRow> reservations = new ArrayList<>();
    final List<OrderLogRow> orders = new ArrayList<>();
    final List<PaymentOperationLogRow> paymentOperations = new ArrayList<>();
    final AtomicBoolean failOrdersQuery = new AtomicBoolean(false);
    Runnable onReservationQuery;

    @Override
    public List<OrderReservationLogRow> findOrderReservationLogs(
        LocalDateTime lastUpdatedAt, Long lastId, int limit) {
      if (onReservationQuery != null) {
        onReservationQuery.run();
      }
      return reservations.stream()
          .filter(r -> isAfter(r.updatedAt(), r.id(), lastUpdatedAt, lastId))
          .sorted(
              Comparator.comparing(OrderReservationLogRow::updatedAt)
                  .thenComparing(OrderReservationLogRow::id))
          .limit(limit)
          .toList();
    }

    @Override
    public List<OrderLogRow> findOrderLogs(LocalDateTime lastUpdatedAt, Long lastId, int limit) {
      if (failOrdersQuery.get()) {
        throw new IllegalStateException("Simulated orders DB failure");
      }
      return orders.stream()
          .filter(r -> isAfter(r.updatedAt(), r.id(), lastUpdatedAt, lastId))
          .sorted(Comparator.comparing(OrderLogRow::updatedAt).thenComparing(OrderLogRow::id))
          .limit(limit)
          .toList();
    }

    @Override
    public List<PaymentOperationLogRow> findPaymentOperationLogs(
        LocalDateTime lastUpdatedAt, Long lastId, int limit) {
      return paymentOperations.stream()
          .filter(r -> isAfter(r.updatedAt(), r.id(), lastUpdatedAt, lastId))
          .sorted(
              Comparator.comparing(PaymentOperationLogRow::updatedAt)
                  .thenComparing(PaymentOperationLogRow::id))
          .limit(limit)
          .toList();
    }

    private boolean isAfter(
        LocalDateTime updatedAt, Long id, LocalDateTime lastUpdatedAt, Long lastId) {
      if (lastUpdatedAt == null || lastId == null) {
        return true;
      }
      int cmp = updatedAt.compareTo(lastUpdatedAt);
      return cmp > 0 || (cmp == 0 && id > lastId);
    }
  }
}
