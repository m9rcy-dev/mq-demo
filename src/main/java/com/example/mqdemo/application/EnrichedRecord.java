package com.example.mqdemo.application;

public record EnrichedRecord(
        String businessKey,
        String name,
        String status,
        String enrichedValue,
        String sourceEventId,
        String correlationId,
        String sourceType
) {
}
