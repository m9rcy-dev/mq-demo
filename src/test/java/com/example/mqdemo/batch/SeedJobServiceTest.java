package com.example.mqdemo.batch;

import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobInstance;
import org.springframework.batch.core.JobParameter;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.explore.JobExplorer;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SeedJobServiceTest {

    @Test
    void launchStartsNewExecutionWithIncrementedAttempt() throws Exception {
        Fixture fixture = new Fixture();
        JobExecution prior = fixture.execution(1L, "customers.csv", 1L, BatchStatus.COMPLETED, LocalDateTime.now().minusMinutes(2));
        JobExecution started = fixture.execution(2L, "customers.csv", 2L, BatchStatus.STARTING, LocalDateTime.now());
        fixture.instances = List.of(prior.getJobInstance());
        when(fixture.jobExplorer.getJobExecutions(prior.getJobInstance())).thenReturn(List.of(prior));
        when(fixture.jobLauncher.run(eq(fixture.job), any(JobParameters.class))).thenReturn(started);

        SeedLaunchResult result = fixture.service.launch("customers.csv");

        assertThat(result.mode()).isEqualTo(SeedLaunchMode.STARTED);
        assertThat(result.jobExecutionId()).isEqualTo(2L);
        assertThat(result.path()).isEqualTo("customers.csv");
        verify(fixture.jobLauncher).run(eq(fixture.job), any(JobParameters.class));
    }

    @Test
    void launchReturnsExistingRunningExecution() throws Exception {
        Fixture fixture = new Fixture();
        JobExecution running = fixture.execution(3L, "customers.csv", 1L, BatchStatus.STARTED, LocalDateTime.now());
        fixture.instances = List.of(running.getJobInstance());
        when(fixture.jobExplorer.getJobExecutions(running.getJobInstance())).thenReturn(List.of(running));

        SeedLaunchResult result = fixture.service.launch("customers.csv");

        assertThat(result.mode()).isEqualTo(SeedLaunchMode.ALREADY_RUNNING);
        assertThat(result.jobExecutionId()).isEqualTo(3L);
        verify(fixture.jobLauncher, never()).run(any(), any());
        verify(fixture.jobOperator, never()).restart(any(Long.class));
    }

    @Test
    void launchRestartsLatestFailedExecution() throws Exception {
        Fixture fixture = new Fixture();
        JobExecution failed = fixture.execution(4L, "customers.csv", 2L, BatchStatus.FAILED, LocalDateTime.now().minusMinutes(1));
        JobExecution restarted = fixture.execution(5L, "customers.csv", 2L, BatchStatus.STARTING, LocalDateTime.now());
        fixture.instances = List.of(failed.getJobInstance());
        when(fixture.jobExplorer.getJobExecutions(failed.getJobInstance())).thenReturn(List.of(failed));
        when(fixture.jobOperator.restart(4L)).thenReturn(5L);
        when(fixture.jobExplorer.getJobExecution(5L)).thenReturn(restarted);

        SeedLaunchResult result = fixture.service.launch("customers.csv");

        assertThat(result.mode()).isEqualTo(SeedLaunchMode.RESTARTED);
        assertThat(result.jobExecutionId()).isEqualTo(5L);
        verify(fixture.jobOperator).restart(4L);
    }

    @Test
    void getExecutionAndFindExecutionsProjectViews() {
        Fixture fixture = new Fixture();
        JobExecution first = fixture.execution(6L, "customers.csv", 1L, BatchStatus.COMPLETED, LocalDateTime.now().minusMinutes(3));
        JobExecution second = fixture.execution(7L, "customers.csv", 2L, BatchStatus.FAILED, LocalDateTime.now().minusMinutes(1));
        fixture.instances = List.of(first.getJobInstance(), second.getJobInstance());
        when(fixture.jobExplorer.getJobExecutions(first.getJobInstance())).thenReturn(List.of(first));
        when(fixture.jobExplorer.getJobExecutions(second.getJobInstance())).thenReturn(List.of(second));
        when(fixture.jobExplorer.getJobExecution(7L)).thenReturn(second);

        SeedExecutionView execution = fixture.service.getExecution(7L);
        List<SeedExecutionView> executions = fixture.service.findExecutions("customers.csv");

        assertThat(execution.jobExecutionId()).isEqualTo(7L);
        assertThat(execution.attempt()).isEqualTo(2L);
        assertThat(executions).hasSize(2);
        assertThat(executions.getFirst().jobExecutionId()).isEqualTo(7L);

        List<SeedExecutionView> allExecutions = fixture.service.findExecutions(null);
        assertThat(allExecutions).hasSize(2);
    }

    @Test
    void recoverStaleExecutionsMarksOldRunningExecutionFailed() {
        Fixture fixture = new Fixture();
        JobExecution stale = fixture.execution(8L, "customers.csv", 1L, BatchStatus.STARTED, LocalDateTime.now().minusMinutes(10));
        fixture.instances = List.of(stale.getJobInstance());
        when(fixture.jobExplorer.getJobExecutions(stale.getJobInstance())).thenReturn(List.of(stale));

        fixture.service.recoverStaleExecutions();

        assertThat(stale.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(stale.getExitStatus().getExitCode()).isEqualTo("FAILED");
        verify(fixture.jobRepository).update(stale);
    }

    @Test
    void schedulerLaunchesWhenPathConfigured() throws Exception {
        SeedJobService service = mock(SeedJobService.class);
        SeedJobScheduler scheduler = new SeedJobScheduler(service, "customers.csv");

        scheduler.runScheduledSeed();

        verify(service).launch("customers.csv");
    }

    @Test
    void schedulerSkipsWhenPathMissing() throws Exception {
        SeedJobService service = mock(SeedJobService.class);
        SeedJobScheduler scheduler = new SeedJobScheduler(service, " ");

        scheduler.runScheduledSeed();

        verify(service, never()).launch(any());
    }

    @Test
    void schedulerSkipsWhenPathIsNull() throws Exception {
        SeedJobService service = mock(SeedJobService.class);
        SeedJobScheduler scheduler = new SeedJobScheduler(service, null);

        scheduler.runScheduledSeed();

        verify(service, never()).launch(any());
    }

    @Test
    void launchResultAndExecutionViewRecordsExposeValues() {
        SeedLaunchResult launchResult = new SeedLaunchResult(10L, "csvSeedJob", BatchStatus.STARTING, SeedLaunchMode.STARTED, "customers.csv");
        SeedExecutionView executionView = new SeedExecutionView(11L, "csvSeedJob", BatchStatus.COMPLETED, "customers.csv", 3L,
                java.time.Instant.parse("2026-04-21T00:00:00Z"),
                java.time.Instant.parse("2026-04-21T00:00:01Z"),
                java.time.Instant.parse("2026-04-21T00:00:02Z"),
                "COMPLETED", "done");

        assertThat(launchResult.jobExecutionId()).isEqualTo(10L);
        assertThat(launchResult.mode()).isEqualTo(SeedLaunchMode.STARTED);
        assertThat(executionView.jobExecutionId()).isEqualTo(11L);
        assertThat(executionView.exitCode()).isEqualTo("COMPLETED");
    }

    @Test
    void getExecutionRejectsUnknownExecution() {
        Fixture fixture = new Fixture();
        when(fixture.jobExplorer.getJobExecution(999L)).thenReturn(null);

        assertThatThrownBy(() -> fixture.service.getExecution(999L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No job execution found for id=999");
    }

    @Test
    void findExecutionsHandlesMissingMetadataFields() {
        Fixture fixture = new Fixture();
        JobInstance instance = new JobInstance(12L, SeedJobService.JOB_NAME);
        JobExecution execution = new JobExecution(instance, 12L, new JobParameters());
        execution.setStatus(BatchStatus.STOPPED);
        execution.setCreateTime(LocalDateTime.now().minusMinutes(1));
        execution.setStartTime(null);
        execution.setEndTime(null);
        execution.setExitStatus(null);
        fixture.instances = List.of(instance);
        when(fixture.jobExplorer.getJobExecutions(instance)).thenReturn(List.of(execution));
        when(fixture.jobExplorer.getJobExecution(12L)).thenReturn(execution);

        SeedExecutionView view = fixture.service.getExecution(12L);

        assertThat(view.path()).isNull();
        assertThat(view.attempt()).isEqualTo(0L);
        assertThat(view.startTime()).isNull();
        assertThat(view.endTime()).isNull();
        assertThat(view.exitCode()).isNull();
        assertThat(view.exitDescription()).isNull();
    }

    @Test
    void launchUsesCreateTimeWhenStartTimeMissingAndSupportsStringAttemptValues() throws Exception {
        Fixture fixture = new Fixture();
        JobExecution stale = fixture.executionWithoutTypedAttempt(13L, "customers.csv", "4", BatchStatus.STARTED, LocalDateTime.now().minusMinutes(10));
        stale.setStartTime(null);
        JobExecution restarted = fixture.execution(14L, "customers.csv", 4L, BatchStatus.STARTING, LocalDateTime.now());
        fixture.instances = List.of(stale.getJobInstance());
        when(fixture.jobExplorer.getJobExecutions(stale.getJobInstance())).thenReturn(List.of(stale));
        when(fixture.jobOperator.restart(13L)).thenReturn(14L);
        when(fixture.jobExplorer.getJobExecution(14L)).thenReturn(restarted);

        SeedLaunchResult result = fixture.service.launch("customers.csv");

        assertThat(result.mode()).isEqualTo(SeedLaunchMode.RESTARTED);
        assertThat(stale.getStatus()).isEqualTo(BatchStatus.FAILED);
        verify(fixture.jobRepository).update(stale);
    }

    private static final class Fixture {
        private final JobLauncher jobLauncher = mock(JobLauncher.class);
        private final JobOperator jobOperator = mock(JobOperator.class);
        private final JobExplorer jobExplorer = mock(JobExplorer.class);
        private final JobRepository jobRepository = mock(JobRepository.class);
        private final Job job = mock(Job.class);
        private List<JobInstance> instances = List.of();
        private final SeedJobService service;

        private Fixture() {
            when(jobExplorer.getJobInstances(SeedJobService.JOB_NAME, 0, 100)).thenAnswer(invocation -> instances);
            service = new SeedJobService(jobLauncher, jobOperator, jobExplorer, jobRepository, job, Duration.ofMinutes(5));
        }

        private JobExecution execution(long id,
                                       String path,
                                       long attempt,
                                       BatchStatus status,
                                       LocalDateTime createTime) {
            JobInstance instance = new JobInstance(id, SeedJobService.JOB_NAME);
            JobParameters parameters = new JobParametersBuilder()
                    .addString(SeedJobService.PATH_PARAMETER, path)
                    .addLong(SeedJobService.ATTEMPT_PARAMETER, attempt)
                    .toJobParameters();
            JobExecution execution = new JobExecution(instance, id, parameters);
            execution.setStatus(status);
            execution.setCreateTime(createTime);
            execution.setStartTime(createTime);
            execution.setExitStatus(ExitStatus.EXECUTING);
            when(jobExplorer.getJobExecution(id)).thenReturn(execution);
            return execution;
        }

        private JobExecution executionWithoutTypedAttempt(long id,
                                                          String path,
                                                          String attempt,
                                                          BatchStatus status,
                                                          LocalDateTime createTime) {
            JobInstance instance = new JobInstance(id, SeedJobService.JOB_NAME);
            JobParameters parameters = new JobParametersBuilder()
                    .addString(SeedJobService.PATH_PARAMETER, path)
                    .addString(SeedJobService.ATTEMPT_PARAMETER, attempt)
                    .toJobParameters();
            JobExecution execution = new JobExecution(instance, id, parameters);
            execution.setStatus(status);
            execution.setCreateTime(createTime);
            execution.setStartTime(createTime);
            execution.setExitStatus(ExitStatus.EXECUTING);
            when(jobExplorer.getJobExecution(id)).thenReturn(execution);
            return execution;
        }
    }
}
