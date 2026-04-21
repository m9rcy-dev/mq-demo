package com.example.mqdemo.batch;

import com.example.mqdemo.application.RecordIngestionService;
import com.example.mqdemo.application.UpsertRecordCommand;
import com.example.mqdemo.config.BatchConfig;
import com.example.mqdemo.config.JmsConfig;
import com.example.mqdemo.config.RetryConfig;
import jakarta.jms.ConnectionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobInstance;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.support.transaction.ResourcelessTransactionManager;
import org.springframework.util.ErrorHandler;
import org.springframework.jms.config.DefaultJmsListenerContainerFactory;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BatchAndConfigTest {

    @Test
    void csvSeedProcessorDelegatesToFactory() throws Exception {
        com.example.mqdemo.application.RecordCommandFactory factory = mock(com.example.mqdemo.application.RecordCommandFactory.class);
        CsvSeedProcessor processor = new CsvSeedProcessor(factory);
        CsvSeedRow row = new CsvSeedRow();
        UpsertRecordCommand command = new UpsertRecordCommand("CUST-1", "Alice", "ACTIVE", true, "evt-1", "corr-1", "CSV");
        when(factory.fromCsv(row)).thenReturn(command);

        UpsertRecordCommand processed = processor.process(row);

        assertThat(processed).isEqualTo(command);
    }

    @Test
    void csvSeedWriterUpsertsEachCommand() throws Exception {
        RecordIngestionService ingestionService = mock(RecordIngestionService.class);
        CsvSeedWriter writer = new CsvSeedWriter(ingestionService);
        UpsertRecordCommand one = new UpsertRecordCommand("CUST-1", "Alice", "ACTIVE", true, "evt-1", "corr-1", "CSV");
        UpsertRecordCommand two = new UpsertRecordCommand("CUST-2", "Bob", "ACTIVE", false, "evt-2", "corr-2", "CSV");

        writer.write(new Chunk<>(List.of(one, two)));

        verify(ingestionService).upsert(one);
        verify(ingestionService).upsert(two);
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

        row.setBusinessKey("CUST-3");
        row.setName("Charlie");
        row.setStatus("ACTIVE");
        row.setEnrich(true);

        assertThat(row.getBusinessKey()).isEqualTo("CUST-3");
        assertThat(row.getName()).isEqualTo("Charlie");
        assertThat(row.getStatus()).isEqualTo("ACTIVE");
        assertThat(row.isEnrich()).isTrue();
    }

    @Test
    void jmsConfigCreatesTopicBeans() {
        JmsConfig config = new JmsConfig();
        ConnectionFactory connectionFactory = mock(ConnectionFactory.class);

        DefaultJmsListenerContainerFactory factory = config.topicListenerFactory(connectionFactory);
        JmsTemplate template = config.jmsTemplate(connectionFactory);

        assertThat(ReflectionTestUtils.getField(factory, "pubSubDomain")).isEqualTo(true);
        assertThat(ReflectionTestUtils.getField(factory, "subscriptionDurable")).isEqualTo(true);
        assertThat(ReflectionTestUtils.getField(factory, "sessionTransacted")).isEqualTo(true);
        assertThat(ReflectionTestUtils.getField(factory, "concurrency")).isEqualTo("1-1");
        ((ErrorHandler) ReflectionTestUtils.getField(factory, "errorHandler")).handleError(new RuntimeException("ignored"));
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

        Step step = config.csvSeedStep(jobRepository, new ResourcelessTransactionManager(), reader, processor, writer, 5);
        Job job = config.csvSeedJob(jobRepository, step);
        JobLauncher launcher = config.asyncJobLauncher(jobRepository);

        Path csv = tempDir.resolve("customers.csv");
        Files.writeString(csv, "businessKey,name,status,enrich\nCUST-1,Alice,ACTIVE,true\n");
        FlatFileItemReader<CsvSeedRow> csvReader = config.csvSeedReader(csv.toString());
        csvReader.open(new org.springframework.batch.item.ExecutionContext());
        CsvSeedRow row = csvReader.read();
        csvReader.close();

        assertThat(step.getName()).isEqualTo("csvSeedStep");
        assertThat(job.getName()).isEqualTo("csvSeedJob");
        assertThat(launcher).isNotNull();
        assertThat(row.getBusinessKey()).isEqualTo("CUST-1");
        assertThat(row.getName()).isEqualTo("Alice");
        assertThat(row.getStatus()).isEqualTo("ACTIVE");
        assertThat(row.isEnrich()).isTrue();
    }

    @Test
    void retryConfigIsInstantiable() {
        assertThat(new RetryConfig()).isNotNull();
    }
}
