package com.example.mqdemo.domain.repository;

import java.time.OffsetDateTime;

public record CustomerRecordView(
        String businessKey,
        String name,
        String status,
        String enrichedValue,
        boolean deleted,
        String sourceEventId,
        String sourceType,
        String correlationId,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
