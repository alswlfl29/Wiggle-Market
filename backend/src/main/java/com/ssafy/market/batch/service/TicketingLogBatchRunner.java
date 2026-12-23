package com.ssafy.market.batch.service;

import com.ssafy.market.batch.domain.TicketingBatchRunRecord;
import com.ssafy.market.batch.domain.TicketingLogSource;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!bootstrap")
public class TicketingLogBatchRunner {

  private static final Logger log = LoggerFactory.getLogger(TicketingLogBatchRunner.class);

  private final JobOperator jobOperator;
  private final Job ticketingLogCollectionJob;
  private final TicketingLogFileStore fileStore;
  private final Clock clock;
  private final AtomicBoolean running = new AtomicBoolean(false);

  @Autowired
  public TicketingLogBatchRunner(
      @Qualifier("ticketingBatchJobOperator") JobOperator jobOperator,
      @Qualifier("ticketingLogCollectionJob") Job ticketingLogCollectionJob,
      TicketingLogFileStore fileStore) {
    this(jobOperator, ticketingLogCollectionJob, fileStore, Clock.systemUTC());
  }

  TicketingLogBatchRunner(
      JobOperator jobOperator,
      Job ticketingLogCollectionJob,
      TicketingLogFileStore fileStore,
      Clock clock) {
    this.jobOperator = jobOperator;
    this.ticketingLogCollectionJob = ticketingLogCollectionJob;
    this.fileStore = fileStore;
    this.clock = clock;
  }

  public TicketingBatchRunRecord runCollection() {
    LocalDateTime startedAt = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
    if (!running.compareAndSet(false, true)) {
      TicketingBatchRunRecord skipped =
          new TicketingBatchRunRecord(
              null,
              "SKIPPED_ALREADY_RUNNING",
              startedAt,
              startedAt,
              0,
              0,
              0,
              null,
              "Previous ticketing log collection job is still running");
      fileStore.appendRunRecord(skipped);
      log.warn("Ticketing log batch skipped because previous execution is still running");
      return skipped;
    }

    try {
      JobParameters parameters =
          new JobParametersBuilder().addLong("runEpochMillis", clock.millis()).toJobParameters();
      JobExecution execution = jobOperator.start(ticketingLogCollectionJob, parameters);
      LocalDateTime finishedAt = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));

      int reservations = readCount(execution, TicketingLogSource.ORDER_RESERVATIONS);
      int orders = readCount(execution, TicketingLogSource.ORDERS);
      int paymentOps = readCount(execution, TicketingLogSource.PAYMENT_OPERATIONS);

      String errorType = null;
      String errorMessage = null;
      if (execution.getStatus() != BatchStatus.COMPLETED) {
        Throwable failure = firstFailure(execution);
        if (failure != null) {
          errorType = failure.getClass().getSimpleName();
          errorMessage = sanitizeMessage(failure.getMessage());
        } else {
          errorType = "BatchExecutionFailure";
          errorMessage = "Batch finished with status " + execution.getStatus();
        }
      }

      TicketingBatchRunRecord record =
          new TicketingBatchRunRecord(
              execution.getId(),
              execution.getStatus().name(),
              startedAt,
              finishedAt,
              reservations,
              orders,
              paymentOps,
              errorType,
              errorMessage);
      fileStore.appendRunRecord(record);
      return record;
    } catch (Exception e) {
      LocalDateTime finishedAt = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
      TicketingBatchRunRecord failed =
          new TicketingBatchRunRecord(
              null,
              BatchStatus.FAILED.name(),
              startedAt,
              finishedAt,
              0,
              0,
              0,
              e.getClass().getSimpleName(),
              sanitizeMessage(e.getMessage()));
      fileStore.appendRunRecord(failed);
      log.error("Ticketing log batch execution failed: {}", failed.errorType(), e);
      return failed;
    } finally {
      running.set(false);
    }
  }

  private int readCount(JobExecution execution, TicketingLogSource source) {
    String key = TicketingLogBatchConfig.COLLECTED_COUNT_KEY_PREFIX + source.name();
    return execution.getExecutionContext().containsKey(key)
        ? execution.getExecutionContext().getInt(key)
        : 0;
  }

  private Throwable firstFailure(JobExecution execution) {
    List<Throwable> failures = execution.getAllFailureExceptions();
    return failures.isEmpty() ? null : failures.get(0);
  }

  private String sanitizeMessage(String message) {
    if (message == null || message.isBlank()) {
      return "Unexpected batch error";
    }
    String singleLine = message.replace('\r', ' ').replace('\n', ' ').trim();
    return singleLine.length() > 200 ? singleLine.substring(0, 200) : singleLine;
  }
}
