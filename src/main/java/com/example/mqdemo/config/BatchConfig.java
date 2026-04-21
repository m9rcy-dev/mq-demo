package com.example.mqdemo.config;

import com.example.mqdemo.application.UpsertRecordCommand;
import com.example.mqdemo.batch.CsvSeedProcessor;
import com.example.mqdemo.batch.CsvSeedRow;
import com.example.mqdemo.batch.CsvSeedWriter;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.batch.item.file.mapping.BeanWrapperFieldSetMapper;
import org.springframework.batch.item.file.mapping.DefaultLineMapper;
import org.springframework.batch.item.file.separator.DefaultRecordSeparatorPolicy;
import org.springframework.batch.item.file.transform.DelimitedLineTokenizer;
import org.springframework.batch.item.support.builder.CompositeItemProcessorBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.batch.core.launch.support.TaskExecutorJobLauncher;

@Configuration
public class BatchConfig {

    @Bean
    public Job csvSeedJob(JobRepository jobRepository, Step csvSeedStep) {
        return new JobBuilder("csvSeedJob", jobRepository)
                .start(csvSeedStep)
                .build();
    }

    @Bean
    @Qualifier("asyncJobLauncher")
    public JobLauncher asyncJobLauncher(JobRepository jobRepository) throws Exception {
        TaskExecutorJobLauncher launcher = new TaskExecutorJobLauncher();
        launcher.setJobRepository(jobRepository);
        launcher.setTaskExecutor(new SimpleAsyncTaskExecutor("csv-seed-"));
        launcher.afterPropertiesSet();
        return launcher;
    }

    @Bean
    public Step csvSeedStep(JobRepository jobRepository,
                            PlatformTransactionManager transactionManager,
                            FlatFileItemReader<CsvSeedRow> csvSeedReader,
                            CsvSeedProcessor csvSeedProcessor,
                            CsvSeedWriter csvSeedWriter,
                            @Value("${app.seed.chunk-size:50}") int chunkSize) {
        return new StepBuilder("csvSeedStep", jobRepository)
                .<CsvSeedRow, UpsertRecordCommand>chunk(chunkSize, transactionManager)
                .reader(csvSeedReader)
                .processor(new CompositeItemProcessorBuilder<CsvSeedRow, UpsertRecordCommand>()
                        .delegates(csvSeedProcessor)
                        .build())
                .writer(csvSeedWriter)
                .faultTolerant()
                .skipLimit(100)
                .build();
    }

    @Bean
    @StepScope
    public FlatFileItemReader<CsvSeedRow> csvSeedReader(
            @Value("#{jobParameters['path']}") String path) {

        BeanWrapperFieldSetMapper<CsvSeedRow> fieldSetMapper = new BeanWrapperFieldSetMapper<>();
        fieldSetMapper.setTargetType(CsvSeedRow.class);

        DelimitedLineTokenizer tokenizer = new DelimitedLineTokenizer();
        tokenizer.setNames("businessKey", "name", "status", "enrich");

        DefaultLineMapper<CsvSeedRow> lineMapper = new DefaultLineMapper<>();
        lineMapper.setLineTokenizer(tokenizer);
        lineMapper.setFieldSetMapper(fieldSetMapper);

        return new FlatFileItemReaderBuilder<CsvSeedRow>()
                .name("csvSeedReader")
                .resource(new FileSystemResource(path))
                .linesToSkip(1)
                .recordSeparatorPolicy(new DefaultRecordSeparatorPolicy())
                .lineMapper(lineMapper)
                .build();
    }
}
