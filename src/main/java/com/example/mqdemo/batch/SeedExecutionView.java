package com.example.mqdemo.batch;

import org.springframework.batch.core.BatchStatus;

import java.time.Instant;

public record SeedExecutionView(
        Long jobExecutionId,
        String jobName,
        BatchStatus status,
        String path,
        Long attempt,
        Instant createTime,
        Instant startTime,
        Instant endTime,
        String exitCode,
        String exitDescription
) {
}
