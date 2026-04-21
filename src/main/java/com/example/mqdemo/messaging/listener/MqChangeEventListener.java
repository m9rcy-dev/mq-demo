package com.example.mqdemo.messaging.listener;

import com.example.mqdemo.application.RecordDeletionService;
import com.example.mqdemo.application.RecordIngestionService;
import com.example.mqdemo.messaging.model.DomainChangeEvent;
import com.example.mqdemo.messaging.orchestration.EventOrchestrator;
import com.example.mqdemo.messaging.parser.MqEventParser;
import com.example.mqdemo.support.exception.NonRetryableProcessingException;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.stereotype.Component;

@Component
public class MqChangeEventListener {

    private static final Logger log = LoggerFactory.getLogger(MqChangeEventListener.class);

    private final MqEventParser mqEventParser;
    private final EventOrchestrator eventOrchestrator;
    private final RecordIngestionService recordIngestionService;
    private final RecordDeletionService recordDeletionService;
    private final String topic;

    public MqChangeEventListener(MqEventParser mqEventParser,
                                 EventOrchestrator eventOrchestrator,
                                 RecordIngestionService recordIngestionService,
                                 RecordDeletionService recordDeletionService,
                                 @Value("${app.mq.topic}") String topic) {
        this.mqEventParser = mqEventParser;
        this.eventOrchestrator = eventOrchestrator;
        this.recordIngestionService = recordIngestionService;
        this.recordDeletionService = recordDeletionService;
        this.topic = topic;
    }

    @JmsListener(
            destination = "${app.mq.topic}",
            containerFactory = "topicListenerFactory",
            subscription = "${app.mq.subscription}"
    )
    public void onMessage(String rawMessage,
                          Message jmsMessage) throws JMSException {
        String jmsMessageId = jmsMessage.getJMSMessageID();
        DomainChangeEvent event = null;
        try {
            event = mqEventParser.parse(rawMessage, jmsMessageId, jmsMessage.getJMSCorrelationID());
            log.info("Received MQ eventId={}, type={}, key={}, topic={}",
                    event.eventId(), event.eventType(), event.aggregateKey(), topic);
            eventOrchestrator.route(event);
        } catch (NonRetryableProcessingException ex) {
            log.error("Non-retryable MQ error. messageId={}, error={}", jmsMessageId, ex.getMessage(), ex);
            if (event != null && event.eventType() == com.example.mqdemo.messaging.model.EventType.DELETE) {
                recordDeletionService.recordFailure(event.eventId(), event.correlationId(), "MQ",
                        ex.getClass().getSimpleName(), ex.getMessage(), event.rawPayload());
            } else {
                String eventId = event != null ? event.eventId() : jmsMessageId;
                String correlationId = event != null ? event.correlationId() : jmsMessageId;
                String payload = event != null ? event.rawPayload() : rawMessage;
                recordIngestionService.recordFailure(eventId, correlationId, "MQ",
                        ex.getClass().getSimpleName(), ex.getMessage(), payload);
            }
            // swallow non-retryable exceptions so the poisoned message does not loop forever in this demo
        }
    }
}
