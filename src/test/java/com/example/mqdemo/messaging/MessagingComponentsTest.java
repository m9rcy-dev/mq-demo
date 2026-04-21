package com.example.mqdemo.messaging;

import com.example.mqdemo.application.RecordCommandFactory;
import com.example.mqdemo.application.RecordDeletionService;
import com.example.mqdemo.application.RecordIngestionService;
import com.example.mqdemo.messaging.listener.MqChangeEventListener;
import com.example.mqdemo.messaging.model.DomainChangeEvent;
import com.example.mqdemo.messaging.model.EventType;
import com.example.mqdemo.messaging.orchestration.DeleteRecordHandler;
import com.example.mqdemo.messaging.orchestration.DomainEventHandler;
import com.example.mqdemo.messaging.orchestration.EventOrchestrator;
import com.example.mqdemo.messaging.orchestration.NewRecordHandler;
import com.example.mqdemo.messaging.orchestration.UpdateRecordHandler;
import com.example.mqdemo.messaging.parser.MqEventParser;
import com.example.mqdemo.support.exception.NonRetryableProcessingException;
import com.example.mqdemo.support.exception.ValidationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MessagingComponentsTest {

    @Test
    void mqEventParserParsesHappyPath() {
        MqEventParser parser = new MqEventParser(new ObjectMapper());

        DomainChangeEvent event = parser.parse("""
                {
                  "eventId": "evt-1",
                  "eventType": "new",
                  "aggregateKey": "CUST-1",
                  "eventTime": "2026-04-21T08:30:00Z",
                  "sourceSystem": "CRM",
                  "payload": {
                    "name": "Alice",
                    "status": "ACTIVE",
                    "enrich": true
                  }
                }
                """, "ID:1", "CORR-1");

        assertThat(event.eventId()).isEqualTo("evt-1");
        assertThat(event.eventType()).isEqualTo(EventType.NEW);
        assertThat(event.aggregateKey()).isEqualTo("CUST-1");
        assertThat(event.eventTime()).isEqualTo(Instant.parse("2026-04-21T08:30:00Z"));
        assertThat(event.sourceSystem()).isEqualTo("CRM");
        assertThat(event.payload()).containsEntry("name", "Alice");
        assertThat(event.correlationId()).isEqualTo("CORR-1");
    }

    @Test
    void mqEventParserUsesDefaults() {
        MqEventParser parser = new MqEventParser(new ObjectMapper());

        DomainChangeEvent event = parser.parse("""
                {
                  "eventType": "DELETE",
                  "payload": "ignored"
                }
                """, "ID:2", "");

        assertThat(event.eventId()).isNotBlank();
        assertThat(event.eventType()).isEqualTo(EventType.DELETE);
        assertThat(event.sourceSystem()).isEqualTo("UNKNOWN");
        assertThat(event.payload()).isEmpty();
        assertThat(event.correlationId()).isEqualTo("ID:2");
        assertThat(event.eventTime()).isNotNull();
    }

    @Test
    void mqEventParserFallsBackToEventIdWhenNoJmsIdentifiersExist() {
        MqEventParser parser = new MqEventParser(new ObjectMapper());

        DomainChangeEvent event = parser.parse("""
                {
                  "eventId": "evt-no-jms",
                  "eventType": "UPDATE",
                  "aggregateKey": "CUST-10",
                  "payload": {}
                }
                """, null, null);

        assertThat(event.correlationId()).isEqualTo("evt-no-jms");
    }

    @Test
    void mqEventParserWrapsParseFailures() {
        MqEventParser parser = new MqEventParser(new ObjectMapper());

        assertThatThrownBy(() -> parser.parse("{bad-json", "ID:3", null))
                .isInstanceOf(NonRetryableProcessingException.class)
                .hasMessage("Failed to parse MQ message");
    }

    @Test
    void eventOrchestratorRoutesToMatchingHandler() {
        DomainEventHandler handler = mock(DomainEventHandler.class);
        when(handler.supports()).thenReturn(EventType.NEW);
        EventOrchestrator orchestrator = new EventOrchestrator(List.of(handler));
        DomainChangeEvent event = event(EventType.NEW, "CUST-1");

        orchestrator.route(event);

        verify(handler).handle(event);
    }

    @Test
    void eventOrchestratorRejectsUnsupportedEventType() {
        EventOrchestrator orchestrator = new EventOrchestrator(List.of());

        assertThatThrownBy(() -> orchestrator.route(event(EventType.UPDATE, "CUST-1")))
                .isInstanceOf(NonRetryableProcessingException.class)
                .hasMessageContaining("eventType=UPDATE");
    }

    @Test
    void newRecordHandlerBuildsAndUpsertsCommand() {
        RecordCommandFactory commandFactory = mock(RecordCommandFactory.class);
        RecordIngestionService ingestionService = mock(RecordIngestionService.class);
        NewRecordHandler handler = new NewRecordHandler(commandFactory, ingestionService);
        DomainChangeEvent event = event(EventType.NEW, "CUST-2");

        handler.handle(event);

        verify(commandFactory).fromEvent(event);
        verify(ingestionService).upsert(any());
        assertThat(handler.supports()).isEqualTo(EventType.NEW);
    }

    @Test
    void updateRecordHandlerBuildsAndUpsertsCommand() {
        RecordCommandFactory commandFactory = mock(RecordCommandFactory.class);
        RecordIngestionService ingestionService = mock(RecordIngestionService.class);
        UpdateRecordHandler handler = new UpdateRecordHandler(commandFactory, ingestionService);
        DomainChangeEvent event = event(EventType.UPDATE, "CUST-3");

        handler.handle(event);

        verify(commandFactory).fromEvent(event);
        verify(ingestionService).upsert(any());
        assertThat(handler.supports()).isEqualTo(EventType.UPDATE);
    }

    @Test
    void deleteRecordHandlerDeletesWithBusinessKey() {
        RecordDeletionService deletionService = mock(RecordDeletionService.class);
        DeleteRecordHandler handler = new DeleteRecordHandler(deletionService);
        DomainChangeEvent event = event(EventType.DELETE, "CUST-4");

        handler.handle(event);

        verify(deletionService).deleteByBusinessKey("CUST-4", "evt-1", "corr-1");
        assertThat(handler.supports()).isEqualTo(EventType.DELETE);
    }

    @Test
    void deleteRecordHandlerRejectsMissingBusinessKey() {
        RecordDeletionService deletionService = mock(RecordDeletionService.class);
        DeleteRecordHandler handler = new DeleteRecordHandler(deletionService);

        assertThatThrownBy(() -> handler.handle(event(EventType.DELETE, " ")))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("aggregateKey is required");
    }

    @Test
    void mqChangeEventListenerRoutesSuccessfulMessage() throws JMSException {
        MqEventParser parser = mock(MqEventParser.class);
        EventOrchestrator orchestrator = mock(EventOrchestrator.class);
        RecordIngestionService ingestionService = mock(RecordIngestionService.class);
        RecordDeletionService deletionService = mock(RecordDeletionService.class);
        MqChangeEventListener listener = new MqChangeEventListener(parser, orchestrator, ingestionService, deletionService, "demo.topic.events");
        Message message = mock(Message.class);
        DomainChangeEvent event = event(EventType.NEW, "CUST-5");
        when(message.getJMSMessageID()).thenReturn("ID:5");
        when(message.getJMSCorrelationID()).thenReturn("CORR-5");
        when(parser.parse("payload", "ID:5", "CORR-5")).thenReturn(event);

        listener.onMessage("payload", message);

        verify(orchestrator).route(event);
        verifyNoInteractions(ingestionService, deletionService);
    }

    @Test
    void mqChangeEventListenerRecordsDeletePoisonMessage() throws JMSException {
        MqEventParser parser = mock(MqEventParser.class);
        EventOrchestrator orchestrator = mock(EventOrchestrator.class);
        RecordIngestionService ingestionService = mock(RecordIngestionService.class);
        RecordDeletionService deletionService = mock(RecordDeletionService.class);
        MqChangeEventListener listener = new MqChangeEventListener(parser, orchestrator, ingestionService, deletionService, "demo.topic.events");
        Message message = mock(Message.class);
        DomainChangeEvent event = event(EventType.DELETE, "CUST-6");
        when(message.getJMSMessageID()).thenReturn("ID:6");
        when(message.getJMSCorrelationID()).thenReturn("CORR-6");
        when(parser.parse("payload", "ID:6", "CORR-6")).thenReturn(event);
        doThrow(new ValidationException("bad delete")).when(orchestrator).route(event);

        listener.onMessage("payload", message);

        verify(deletionService).recordFailure("evt-1", "corr-1", "MQ", "ValidationException", "bad delete", "{}");
        verifyNoInteractions(ingestionService);
    }

    @Test
    void mqChangeEventListenerRecordsUpsertPoisonMessage() throws JMSException {
        MqEventParser parser = mock(MqEventParser.class);
        EventOrchestrator orchestrator = mock(EventOrchestrator.class);
        RecordIngestionService ingestionService = mock(RecordIngestionService.class);
        RecordDeletionService deletionService = mock(RecordDeletionService.class);
        MqChangeEventListener listener = new MqChangeEventListener(parser, orchestrator, ingestionService, deletionService, "demo.topic.events");
        Message message = mock(Message.class);
        DomainChangeEvent event = event(EventType.UPDATE, "CUST-7");
        when(message.getJMSMessageID()).thenReturn("ID:7");
        when(message.getJMSCorrelationID()).thenReturn("CORR-7");
        when(parser.parse("payload", "ID:7", "CORR-7")).thenReturn(event);
        doThrow(new ValidationException("bad update")).when(orchestrator).route(event);

        listener.onMessage("payload", message);

        verify(ingestionService).recordFailure("evt-1", "corr-1", "MQ", "ValidationException", "bad update", "{}");
        verifyNoInteractions(deletionService);
    }

    @Test
    void mqChangeEventListenerRecordsParseFailuresAgainstMessageMetadata() throws JMSException {
        MqEventParser parser = mock(MqEventParser.class);
        EventOrchestrator orchestrator = mock(EventOrchestrator.class);
        RecordIngestionService ingestionService = mock(RecordIngestionService.class);
        RecordDeletionService deletionService = mock(RecordDeletionService.class);
        MqChangeEventListener listener = new MqChangeEventListener(parser, orchestrator, ingestionService, deletionService, "demo.topic.events");
        Message message = mock(Message.class);
        when(message.getJMSMessageID()).thenReturn("ID:8");
        when(parser.parse("raw", "ID:8", null)).thenThrow(new NonRetryableProcessingException("parse error"));

        listener.onMessage("raw", message);

        verify(ingestionService).recordFailure("ID:8", "ID:8", "MQ", "NonRetryableProcessingException", "parse error", "raw");
        verifyNoInteractions(orchestrator, deletionService);
    }

    @Test
    void mqChangeEventListenerPropagatesRetryableFailures() throws JMSException {
        MqEventParser parser = mock(MqEventParser.class);
        EventOrchestrator orchestrator = mock(EventOrchestrator.class);
        RecordIngestionService ingestionService = mock(RecordIngestionService.class);
        RecordDeletionService deletionService = mock(RecordDeletionService.class);
        MqChangeEventListener listener = new MqChangeEventListener(parser, orchestrator, ingestionService, deletionService, "demo.topic.events");
        Message message = mock(Message.class);
        DomainChangeEvent event = event(EventType.NEW, "CUST-9");
        when(message.getJMSMessageID()).thenReturn("ID:9");
        when(parser.parse("payload", "ID:9", null)).thenReturn(event);
        doThrow(new IllegalStateException("transient")).when(orchestrator).route(event);

        assertThatThrownBy(() -> listener.onMessage("payload", message))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("transient");

        verify(ingestionService, never()).recordFailure(any(), any(), any(), any(), any(), any());
        verify(deletionService, never()).recordFailure(any(), any(), any(), any(), any(), any());
    }

    private static DomainChangeEvent event(EventType eventType, String aggregateKey) {
        return new DomainChangeEvent(
                "evt-1",
                eventType,
                aggregateKey,
                Instant.parse("2026-04-21T00:00:00Z"),
                "CRM",
                Map.of("name", "Alice", "status", "ACTIVE"),
                "corr-1",
                "{}"
        );
    }
}
