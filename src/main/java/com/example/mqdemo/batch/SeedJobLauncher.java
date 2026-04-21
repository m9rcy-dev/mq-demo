package com.example.mqdemo.batch;

import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.stereotype.Service;

@Service
public class SeedJobLauncher {

    private final JobLauncher jobLauncher;
    private final Job csvSeedJob;

    public SeedJobLauncher(JobLauncher jobLauncher, Job csvSeedJob) {
        this.jobLauncher = jobLauncher;
        this.csvSeedJob = csvSeedJob;
    }

    public JobExecution launch(String path) throws Exception {
        JobParameters parameters = new JobParametersBuilder()
                .addString("path", path)
                .addLong("timestamp", System.currentTimeMillis())
                .toJobParameters();

        return jobLauncher.run(csvSeedJob, parameters);
    }
}
