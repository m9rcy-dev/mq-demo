package com.example.mqdemo.messaging.parser;

import com.example.mqdemo.messaging.model.DomainChangeEvent;
import com.example.mqdemo.messaging.model.EventType;
import com.example.mqdemo.support.exception.NonRetryableProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;

@Component
public class MqEventParser {

    private final ObjectMapper objectMapper;

    public MqEventParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public DomainChangeEvent parse(String rawMessage, String jmsMessageId, String jmsCorrelationId) {
        try {
            Map<String, Object> root = objectMapper.readValue(rawMessage, new TypeReference<>() {});
            Map<String, Object> payload = extractPayload(root);

            String eventId = asString(root.getOrDefault("eventId", UUID.randomUUID().toString()));
            EventType eventType = EventType.valueOf(asString(root.get("eventType")).toUpperCase());
            String aggregateKey = asString(root.get("aggregateKey"));
            Instant eventTime = root.get("eventTime") == null
                    ? Instant.now()
                    : Instant.parse(asString(root.get("eventTime")));
            String sourceSystem = asString(root.getOrDefault("sourceSystem", "UNKNOWN"));
            String correlationId = jmsCorrelationId != null && !jmsCorrelationId.isBlank()
                    ? jmsCorrelationId
                    : (jmsMessageId != null ? jmsMessageId : eventId);

            return new DomainChangeEvent(
                    eventId,
                    eventType,
                    aggregateKey,
                    eventTime,
                    sourceSystem,
                    payload,
                    correlationId,
                    rawMessage
            );
        } catch (Exception ex) {
            throw new NonRetryableProcessingException("Failed to parse MQ message", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractPayload(Map<String, Object> root) {
        Object payload = root.get("payload");
        if (payload instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Collections.emptyMap();
    }

    private String asString(Object value) {
        return value == null ? null : value.toString();
    }
}
