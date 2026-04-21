package com.example.mqdemo.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
public class DemoEventPublisher {

    private final JmsTemplate jmsTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;

    public DemoEventPublisher(JmsTemplate jmsTemplate,
                              ObjectMapper objectMapper,
                              @Value("${app.mq.topic}") String topic) {
        this.jmsTemplate = jmsTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    public void publishSampleNew() {
        publish(Map.of(
                "eventId", UUID.randomUUID().toString(),
                "eventType", "NEW",
                "aggregateKey", "CUST-001",
                "eventTime", Instant.now().toString(),
                "sourceSystem", "CRM",
                "payload", Map.of(
                        "name", "Alice",
                        "status", "ACTIVE",
                        "enrich", true
                )
        ));
    }

    public void publishSampleUpdate() {
        publish(Map.of(
                "eventId", UUID.randomUUID().toString(),
                "eventType", "UPDATE",
                "aggregateKey", "CUST-001",
                "eventTime", Instant.now().toString(),
                "sourceSystem", "CRM",
                "payload", Map.of(
                        "name", "Alice Updated",
                        "status", "ACTIVE",
                        "enrich", false
                )
        ));
    }

    public void publishSampleDelete() {
        publish(Map.of(
                "eventId", UUID.randomUUID().toString(),
                "eventType", "DELETE",
                "aggregateKey", "CUST-001",
                "eventTime", Instant.now().toString(),
                "sourceSystem", "CRM",
                "payload", Map.of()
        ));
    }

    public void publish(Map<String, Object> event) {
        try {
            String payload = objectMapper.writeValueAsString(event);
            jmsTemplate.convertAndSend(topic, payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize demo event", ex);
        }
    }
}
