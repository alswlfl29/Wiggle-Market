package com.ssafy.market.batch.service;

import com.ssafy.market.batch.domain.TicketingLogSource;
import com.ssafy.market.batch.mapper.TicketingLogBatchMapper;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.batch.core.configuration.support.MapJobRegistry;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.launch.support.TaskExecutorJobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.repository.support.ResourcelessJobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.batch.infrastructure.support.transaction.ResourcelessTransactionManager;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@Profile("!bootstrap")
@EnableConfigurationProperties(TicketingLogBatchProperties.class)
public class TicketingLogBatchConfig {

  static final String COLLECTED_COUNT_KEY_PREFIX = "collected.";

  @Configuration
  @Profile("!bootstrap")
  @EnableScheduling
  @ConditionalOnProperty(
      prefix = "app.batch.ticketing-log",
      name = "enabled",
      havingValue = "true",
      matchIfMissing = true)
  static class TicketingLogSchedulingConfiguration {}

  @Bean
  public TicketingLogCheckpointStore ticketingLogCheckpointStore(
      TicketingLogBatchProperties properties, JsonMapper jsonMapper) {
    return new TicketingLogCheckpointStore(Path.of(properties.outputDir()), jsonMapper);
  }

  @Bean
  public TicketingLogFileStore ticketingLogFileStore(
      TicketingLogBatchProperties properties, JsonMapper jsonMapper) {
    return new TicketingLogFileStore(Path.of(properties.outputDir()), jsonMapper);
  }

  @Bean
  public TicketingLogCollector ticketingLogCollector(
      TicketingLogBatchMapper mapper,
      TicketingLogCheckpointStore checkpointStore,
      TicketingLogFileStore fileStore,
      TicketingLogBatchProperties properties) {
    return new TicketingLogCollector(
        mapper, checkpointStore, fileStore, properties.batchSize(), Clock.systemUTC());
  }

  @Bean(name = "ticketingBatchJobRepository")
  public JobRepository ticketingBatchJobRepository() {
    return new ResourcelessJobRepository();
  }

  @Bean(name = "ticketingBatchTransactionManager")
  public PlatformTransactionManager ticketingBatchTransactionManager() {
    return new ResourcelessTransactionManager();
  }

  @Bean(name = "ticketingBatchJobOperator")
  public JobOperator ticketingBatchJobOperator(
      @Qualifier("ticketingBatchJobRepository") JobRepository jobRepository) throws Exception {
    TaskExecutorJobOperator operator = new TaskExecutorJobOperator();
    operator.setJobRepository(jobRepository);
    operator.setJobRegistry(new MapJobRegistry());
    operator.afterPropertiesSet();
    return operator;
  }

  @Bean(name = "collectOrderReservationsStep")
  public Step collectOrderReservationsStep(
      @Qualifier("ticketingBatchJobRepository") JobRepository jobRepository,
      @Qualifier("ticketingBatchTransactionManager") PlatformTransactionManager transactionManager,
      TicketingLogCollector collector) {
    return buildCollectStep(
        "collectOrderReservationsStep",
        TicketingLogSource.ORDER_RESERVATIONS,
        jobRepository,
        transactionManager,
        collector);
  }

  @Bean(name = "collectOrdersStep")
  public Step collectOrdersStep(
      @Qualifier("ticketingBatchJobRepository") JobRepository jobRepository,
      @Qualifier("ticketingBatchTransactionManager") PlatformTransactionManager transactionManager,
      TicketingLogCollector collector) {
    return buildCollectStep(
        "collectOrdersStep",
        TicketingLogSource.ORDERS,
        jobRepository,
        transactionManager,
        collector);
  }

  @Bean(name = "collectPaymentOperationsStep")
  public Step collectPaymentOperationsStep(
      @Qualifier("ticketingBatchJobRepository") JobRepository jobRepository,
      @Qualifier("ticketingBatchTransactionManager") PlatformTransactionManager transactionManager,
      TicketingLogCollector collector) {
    return buildCollectStep(
        "collectPaymentOperationsStep",
        TicketingLogSource.PAYMENT_OPERATIONS,
        jobRepository,
        transactionManager,
        collector);
  }

  @Bean(name = "ticketingLogCollectionJob")
  public Job ticketingLogCollectionJob(
      @Qualifier("ticketingBatchJobRepository") JobRepository jobRepository,
      @Qualifier("collectOrderReservationsStep") Step collectOrderReservationsStep,
      @Qualifier("collectOrdersStep") Step collectOrdersStep,
      @Qualifier("collectPaymentOperationsStep") Step collectPaymentOperationsStep) {
    return new JobBuilder("ticketingLogCollectionJob", jobRepository)
        .start(collectOrderReservationsStep)
        .next(collectOrdersStep)
        .next(collectPaymentOperationsStep)
        .build();
  }

  private Step buildCollectStep(
      String stepName,
      TicketingLogSource source,
      JobRepository jobRepository,
      PlatformTransactionManager transactionManager,
      TicketingLogCollector collector) {
    return new StepBuilder(stepName, jobRepository)
        .tasklet(
            (contribution, chunkContext) -> {
              Long jobExecutionId =
                  chunkContext.getStepContext().getStepExecution().getJobExecutionId();
              int count = collector.collect(source, jobExecutionId);
              chunkContext
                  .getStepContext()
                  .getStepExecution()
                  .getJobExecution()
                  .getExecutionContext()
                  .putInt(COLLECTED_COUNT_KEY_PREFIX + source.name(), count);
              return RepeatStatus.FINISHED;
            },
            transactionManager)
        .build();
  }
}
