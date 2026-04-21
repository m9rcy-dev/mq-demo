package com.example.mqdemo.application;

public record UpsertRecordCommand(
        String businessKey,
        String name,
        String status,
        boolean enrich,
        String eventId,
        String correlationId,
        String sourceType
) {
}
