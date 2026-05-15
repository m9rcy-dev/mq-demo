package com.example.mqdemo.batch;

import com.example.mqdemo.application.BusinessAccountCardsCommand;
import com.example.mqdemo.application.BusinessFacilityCardIngestionService;
import com.example.mqdemo.application.CardDetail;
import com.example.mqdemo.application.CardEnrichmentService;
import com.example.mqdemo.application.CardTokenizationService;
import com.example.mqdemo.domain.repository.BusinessFacilityRepository;
import com.example.mqdemo.domain.repository.CardAccountRepository;
import com.example.mqdemo.domain.repository.CardRepository;
import com.example.mqdemo.config.BatchConfig;
import com.example.mqdemo.config.JmsConfig;
import com.example.mqdemo.config.RetryConfig;
import com.example.mqdemo.support.exception.ValidationException;
import jakarta.jms.ConnectionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobInstance;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.support.transaction.ResourcelessTransactionManager;
import org.springframework.jms.connection.SingleConnectionFactory;
import org.springframework.util.ErrorHandler;
import org.springframework.jms.config.DefaultJmsListenerContainerFactory;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BatchAndConfigTest {

    @Test
    void csvSeedProcessorDelegatesToFactory() throws Exception {
        CardEnrichmentService enrichmentService = mock(CardEnrichmentService.class);
        CardTokenizationService tokenizationService = mock(CardTokenizationService.class);
        CsvSeedProcessor processor = new CsvSeedProcessor(enrichmentService, tokenizationService);
        CsvSeedRow row = new CsvSeedRow();
        row.setBusinessFacilityId("bf-1");
        row.setBusinessName("Acme");
        row.setAccountNumber("ACC-1");
        when(enrichmentService.enrichCards(row)).thenReturn(List.of(
                new CardDetail("4111111111111111", null, "Primary Business Card", "Acme Cardholder 1",
                        java.time.LocalDate.parse("2026-01-01"), java.time.LocalDate.parse("2029-01-01"), "ACTIVE")
        ));
        when(tokenizationService.tokenize("4111111111111111")).thenReturn("tok_1");

        BusinessAccountCardsCommand processed = processor.process(row);

        assertThat(processed.businessFacilityId()).isEqualTo("bf-1");
        assertThat(processed.cards()).extracting(CardDetail::cardNumber).containsExactly("4111111111111111");
        assertThat(processed.cards()).extracting(CardDetail::cardToken).containsExactly("tok_1");
    }

    @Test
    void csvSeedWriterUpsertsEachCommand() throws Exception {
        BusinessFacilityCardIngestionService ingestionService = mock(BusinessFacilityCardIngestionService.class);
        CsvSeedWriter writer = new CsvSeedWriter(ingestionService);
        BusinessAccountCardsCommand one = new BusinessAccountCardsCommand("bf-1", "Acme", "ACC-1", List.of());
        BusinessAccountCardsCommand two = new BusinessAccountCardsCommand("bf-2", "Globex", "ACC-2", List.of());

        writer.write(new Chunk<>(List.of(one, two)));

        verify(ingestionService).upsertBatch(List.of(one, two));
    }

    @Test
    void seedJobLauncherBuildsExpectedParameters() throws Exception {
        JobLauncher jobLauncher = mock(JobLauncher.class);
        Job job = mock(Job.class);
        SeedJobLauncher launcher = new SeedJobLauncher(jobLauncher, job);
        JobExecution execution = new JobExecution(new JobInstance(1L, "csvSeedJob"), new JobParameters());
        when(jobLauncher.run(eq(job), org.mockito.ArgumentMatchers.any(JobParameters.class))).thenReturn(execution);

        JobExecution launched = launcher.launch("customers.csv");

        ArgumentCaptor<JobParameters> captor = ArgumentCaptor.forClass(JobParameters.class);
        verify(jobLauncher).run(eq(job), captor.capture());
        assertThat(launched).isSameAs(execution);
        assertThat(captor.getValue().getString("path")).isEqualTo("customers.csv");
        assertThat(captor.getValue().getLong("timestamp")).isNotNull();
    }

    @Test
    void csvSeedRowExposesMutators() {
        CsvSeedRow row = new CsvSeedRow();

        row.setBusinessFacilityId("bf-3");
        row.setBusinessName("Charlie Co");
        row.setAccountNumber("ACC-3");

        assertThat(row.getBusinessFacilityId()).isEqualTo("bf-3");
        assertThat(row.getBusinessName()).isEqualTo("Charlie Co");
        assertThat(row.getAccountNumber()).isEqualTo("ACC-3");
    }

    @Test
    void jmsConfigCreatesTopicBeans() {
        JmsConfig config = new JmsConfig();
        ConnectionFactory targetConnectionFactory = mock(ConnectionFactory.class);
        SingleConnectionFactory connectionFactory = new SingleConnectionFactory(targetConnectionFactory);

        DefaultJmsListenerContainerFactory factory = config.topicListenerFactory(connectionFactory);
        JmsTemplate template = config.jmsTemplate(connectionFactory);

        assertThat(ReflectionTestUtils.getField(factory, "pubSubDomain")).isEqualTo(true);
        assertThat(ReflectionTestUtils.getField(factory, "subscriptionDurable")).isEqualTo(true);
        assertThat(ReflectionTestUtils.getField(factory, "sessionTransacted")).isEqualTo(true);
        assertThat(ReflectionTestUtils.getField(factory, "concurrency")).isEqualTo("1-1");
        ((ErrorHandler) ReflectionTestUtils.getField(factory, "errorHandler")).handleError(new RuntimeException("ignored"));
        assertThat(ReflectionTestUtils.getField(connectionFactory, "clientId")).isEqualTo("mq-demo-client");
        assertThat(template.isPubSubDomain()).isTrue();
        assertThat(template.getConnectionFactory()).isSameAs(connectionFactory);
    }

    @Test
    void batchConfigCreatesJobAndStepBeans(@TempDir Path tempDir) throws Exception {
        BatchConfig config = new BatchConfig();
        JobRepository jobRepository = mock(JobRepository.class);
        FlatFileItemReader<CsvSeedRow> reader = mock(FlatFileItemReader.class);
        CsvSeedProcessor processor = mock(CsvSeedProcessor.class);
        CsvSeedWriter writer = mock(CsvSeedWriter.class);

        Step step = config.csvSeedStep(jobRepository, new ResourcelessTransactionManager(), reader, processor, writer, 5, 2);
        Job job = config.csvSeedJob(jobRepository, step);
        JobLauncher launcher = config.asyncJobLauncher(jobRepository);

        Path csv = tempDir.resolve("businessAccount.csv");
        Files.writeString(csv, "businessfacilityid,businessName,accountNumber\nbf-1,Acme,ACC-1\n");
        FlatFileItemReader<CsvSeedRow> csvReader = config.csvSeedReader(csv.toString());
        csvReader.open(new org.springframework.batch.item.ExecutionContext());
        CsvSeedRow row = csvReader.read();
        csvReader.close();

        assertThat(step.getName()).isEqualTo("csvSeedStep");
        assertThat(job.getName()).isEqualTo("csvSeedJob");
        assertThat(launcher).isNotNull();
        assertThat(row.getBusinessFacilityId()).isEqualTo("bf-1");
        assertThat(row.getBusinessName()).isEqualTo("Acme");
        assertThat(row.getAccountNumber()).isEqualTo("ACC-1");
    }

    @Test
    void csvSeedProcessorSupportsRowsWithoutCards() throws Exception {
        CardEnrichmentService enrichmentService = mock(CardEnrichmentService.class);
        CardTokenizationService tokenizationService = mock(CardTokenizationService.class);
        CsvSeedProcessor processor = new CsvSeedProcessor(enrichmentService, tokenizationService);
        CsvSeedRow row = new CsvSeedRow();
        row.setBusinessFacilityId("bf-4");
        row.setBusinessName("No Cards Ltd");
        row.setAccountNumber("ACC-4");
        when(enrichmentService.enrichCards(row)).thenReturn(List.of());

        BusinessAccountCardsCommand processed = processor.process(row);

        assertThat(processed.cards()).isEmpty();
        verifyNoInteractions(tokenizationService);
    }

    @Test
    void csvSeedProcessorRejectsMissingFields() {
        CsvSeedProcessor processor = new CsvSeedProcessor(mock(CardEnrichmentService.class), mock(CardTokenizationService.class));
        CsvSeedRow row = new CsvSeedRow();
        row.setBusinessFacilityId(" ");
        row.setBusinessName("Acme");
        row.setAccountNumber("ACC-5");

        assertThatThrownBy(() -> processor.process(row))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("businessFacilityId");
    }

    @Test
    void csvSeedStepStopsAfterSkipLimitIsExceeded(@TempDir Path tempDir) throws Exception {
        BatchConfig config = new BatchConfig();
        Path csv = tempDir.resolve("bad-businessAccount.csv");
        Files.writeString(csv, """
                businessfacilityid,businessName,accountNumber
                bf-1,Acme,ACC-1
                ,Broken One,ACC-2
                ,Broken Two,ACC-3
                """);

        FlatFileItemReader<CsvSeedRow> reader = config.csvSeedReader(csv.toString());
        CsvSeedProcessor processor = new CsvSeedProcessor(new CardEnrichmentService(1, 3), new CardTokenizationService());
        BusinessFacilityRepository facilityRepository = mock(BusinessFacilityRepository.class);
        CardAccountRepository accountRepository = mock(CardAccountRepository.class);
        CardRepository cardRepository = mock(CardRepository.class);
        when(facilityRepository.findAllByExternalFacilityIdIn(anyList())).thenReturn(List.of());
        when(accountRepository.findAllByAccountNumberIn(anyList())).thenReturn(List.of());
        when(cardRepository.findAllByCardNumberIn(anyList())).thenReturn(List.of());
        when(facilityRepository.saveAllAndFlush(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        when(accountRepository.saveAllAndFlush(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        when(cardRepository.saveAllAndFlush(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        CsvSeedWriter writer = new CsvSeedWriter(new BusinessFacilityCardIngestionService(
                facilityRepository,
                accountRepository,
                cardRepository));
        JobRepository jobRepository = mock(JobRepository.class);
        Step step = config.csvSeedStep(jobRepository, new ResourcelessTransactionManager(), reader, processor, writer, 2, 1);
        JobExecution jobExecution = new JobExecution(new JobInstance(1L, "csvSeedJob"), new JobParameters());
        StepExecution stepExecution = new StepExecution("csvSeedStep", jobExecution);

        step.execute(stepExecution);

        assertThat(stepExecution.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(stepExecution.getProcessSkipCount()).isEqualTo(1);
        assertThat(stepExecution.getFailureExceptions()).isNotEmpty();
        assertThat(stepExecution.getWriteCount()).isEqualTo(1);
    }

    @Test
    void retryConfigIsInstantiable() {
        assertThat(new RetryConfig()).isNotNull();
    }
}
