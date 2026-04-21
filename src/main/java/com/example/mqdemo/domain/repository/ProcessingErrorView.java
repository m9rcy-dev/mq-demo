package com.example.mqdemo.domain.repository;

import java.time.OffsetDateTime;

public record ProcessingErrorView(
        Long id,
        String eventId,
        String correlationId,
        String sourceType,
        String errorType,
        String errorMessage,
        String payload,
        OffsetDateTime createdAt
) {
}
