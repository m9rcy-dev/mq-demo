package com.example.mqdemo.batch;

import org.springframework.batch.core.BatchStatus;

public record SeedLaunchResult(
        Long jobExecutionId,
        String jobName,
        BatchStatus status,
        SeedLaunchMode mode,
        String path
) {
}
