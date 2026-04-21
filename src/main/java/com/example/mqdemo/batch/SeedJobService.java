package com.example.mqdemo.batch;

import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobInstance;
import org.springframework.batch.core.JobParameter;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.explore.JobExplorer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class SeedJobService {

    static final String JOB_NAME = "csvSeedJob";
    static final String PATH_PARAMETER = "path";
    static final String ATTEMPT_PARAMETER = "attempt";

    private static final Set<BatchStatus> RESTARTABLE_STATUSES = Set.of(BatchStatus.FAILED, BatchStatus.STOPPED);
    private static final Set<BatchStatus> RUNNING_STATUSES = Set.of(BatchStatus.STARTING, BatchStatus.STARTED, BatchStatus.STOPPING);

    private final JobLauncher jobLauncher;
    private final JobOperator jobOperator;
    private final JobExplorer jobExplorer;
    private final JobRepository jobRepository;
    private final Job csvSeedJob;
    private final Duration staleExecutionThreshold;

    public SeedJobService(@Qualifier("asyncJobLauncher") JobLauncher jobLauncher,
                          JobOperator jobOperator,
                          JobExplorer jobExplorer,
                          JobRepository jobRepository,
                          Job csvSeedJob,
                          @Value("${app.seed.stale-execution-threshold:PT5M}") Duration staleExecutionThreshold) {
        this.jobLauncher = jobLauncher;
        this.jobOperator = jobOperator;
        this.jobExplorer = jobExplorer;
        this.jobRepository = jobRepository;
        this.csvSeedJob = csvSeedJob;
        this.staleExecutionThreshold = staleExecutionThreshold;
    }

    public synchronized SeedLaunchResult launch(String path) throws Exception {
        recoverStaleExecutions();

        Optional<JobExecution> runningExecution = findLatestExecution(path, RUNNING_STATUSES);
        if (runningExecution.isPresent()) {
            JobExecution execution = runningExecution.get();
            return new SeedLaunchResult(execution.getId(), JOB_NAME, execution.getStatus(), SeedLaunchMode.ALREADY_RUNNING, path);
        }

        Optional<JobExecution> restartableExecution = findLatestExecution(path, RESTARTABLE_STATUSES);
        if (restartableExecution.isPresent()) {
            Long restartedId = jobOperator.restart(restartableExecution.get().getId());
            JobExecution restarted = requireExecution(restartedId);
            return new SeedLaunchResult(restarted.getId(), JOB_NAME, restarted.getStatus(), SeedLaunchMode.RESTARTED, path);
        }

        JobParameters parameters = new JobParametersBuilder()
                .addString(PATH_PARAMETER, path)
                .addLong(ATTEMPT_PARAMETER, nextAttempt(path))
                .toJobParameters();
        JobExecution execution = jobLauncher.run(csvSeedJob, parameters);
        return new SeedLaunchResult(execution.getId(), JOB_NAME, execution.getStatus(), SeedLaunchMode.STARTED, path);
    }

    public SeedExecutionView getExecution(long executionId) {
        return toView(requireExecution(executionId));
    }

    public List<SeedExecutionView> findExecutions(String path) {
        return getAllSeedExecutions().stream()
                .filter(execution -> path == null || path.equals(parameter(execution, PATH_PARAMETER)))
                .sorted(Comparator.comparing(JobExecution::getCreateTime, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(this::toView)
                .toList();
    }

    void recoverStaleExecutions() {
        Instant cutoff = Instant.now().minus(staleExecutionThreshold);
        for (JobExecution execution : getAllSeedExecutions()) {
            if (RUNNING_STATUSES.contains(execution.getStatus()) && isStale(execution, cutoff)) {
                execution.setStatus(BatchStatus.FAILED);
                execution.setExitStatus(new ExitStatus("FAILED", "Marked failed after stale execution recovery"));
                execution.setEndTime(java.time.LocalDateTime.now(ZoneOffset.UTC));
                jobRepository.update(execution);
            }
        }
    }

    private boolean isStale(JobExecution execution, Instant cutoff) {
        Instant reference = execution.getStartTime() != null
                ? asInstant(execution.getStartTime())
                : asInstant(execution.getCreateTime());
        return reference.isBefore(cutoff);
    }

    private long nextAttempt(String path) {
        return getAllSeedExecutions().stream()
                .filter(execution -> path.equals(parameter(execution, PATH_PARAMETER)))
                .map(this::attempt)
                .max(Long::compareTo)
                .orElse(0L) + 1;
    }

    private Optional<JobExecution> findLatestExecution(String path, Set<BatchStatus> statuses) {
        return getAllSeedExecutions().stream()
                .filter(execution -> path.equals(parameter(execution, PATH_PARAMETER)))
                .filter(execution -> statuses.contains(execution.getStatus()))
                .max(Comparator.comparing(JobExecution::getCreateTime, Comparator.nullsLast(Comparator.naturalOrder())));
    }

    private List<JobExecution> getAllSeedExecutions() {
        return jobExplorer.getJobInstances(JOB_NAME, 0, 100).stream()
                .map(jobExplorer::getJobExecutions)
                .flatMap(List::stream)
                .toList();
    }

    private String parameter(JobExecution execution, String parameterName) {
        JobParameter<?> parameter = execution.getJobParameters().getParameters().get(parameterName);
        return parameter == null || parameter.getValue() == null ? null : parameter.getValue().toString();
    }

    private JobExecution requireExecution(Long executionId) {
        JobExecution execution = jobExplorer.getJobExecution(executionId);
        if (execution == null) {
            throw new IllegalStateException("No job execution found for id=" + executionId);
        }
        return execution;
    }

    private SeedExecutionView toView(JobExecution execution) {
        return new SeedExecutionView(
                execution.getId(),
                execution.getJobInstance().getJobName(),
                execution.getStatus(),
                parameter(execution, PATH_PARAMETER),
                attempt(execution),
                execution.getCreateTime() == null ? null : asInstant(execution.getCreateTime()),
                execution.getStartTime() == null ? null : asInstant(execution.getStartTime()),
                execution.getEndTime() == null ? null : asInstant(execution.getEndTime()),
                execution.getExitStatus() == null ? null : execution.getExitStatus().getExitCode(),
                execution.getExitStatus() == null ? null : execution.getExitStatus().getExitDescription()
        );
    }

    private Instant asInstant(java.time.LocalDateTime value) {
        return value.atZone(ZoneId.systemDefault()).toInstant();
    }

    private Long attempt(JobExecution execution) {
        JobParameter<?> parameter = execution.getJobParameters().getParameters().get(ATTEMPT_PARAMETER);
        if (parameter == null || parameter.getValue() == null) {
            return 0L;
        }
        Object value = parameter.getValue();
        return value instanceof Number number ? number.longValue() : Long.parseLong(value.toString());
    }
}
