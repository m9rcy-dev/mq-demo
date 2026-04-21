package com.example.mqdemo.messaging.model;

import java.time.Instant;
import java.util.Map;

public record DomainChangeEvent(
        String eventId,
        EventType eventType,
        String aggregateKey,
        Instant eventTime,
        String sourceSystem,
        Map<String, Object> payload,
        String correlationId,
        String rawPayload
) {
}
