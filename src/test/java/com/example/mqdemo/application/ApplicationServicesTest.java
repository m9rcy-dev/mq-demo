package com.example.mqdemo.application;

import com.example.mqdemo.batch.CsvSeedRow;
import com.example.mqdemo.domain.repository.ProcessingErrorRepository;
import com.example.mqdemo.domain.repository.RecordRepository;
import com.example.mqdemo.messaging.model.DomainChangeEvent;
import com.example.mqdemo.messaging.model.EventType;
import com.example.mqdemo.support.audit.ProcessingAuditService;
import com.example.mqdemo.support.exception.RetryableProcessingException;
import com.example.mqdemo.support.exception.ValidationException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.jms.core.JmsTemplate;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ApplicationServicesTest {

    @Test
    void demoEventPublisherPublishesSampleEvents() throws Exception {
        JmsTemplate jmsTemplate = mock(JmsTemplate.class);
        ObjectMapper objectMapper = new ObjectMapper();
        DemoEventPublisher publisher = new DemoEventPublisher(jmsTemplate, objectMapper, "demo.topic.events");

        publisher.publishSampleNew();
        publisher.publishSampleUpdate();
        publisher.publishSampleDelete();

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(jmsTemplate, org.mockito.Mockito.times(3)).convertAndSend(eq("demo.topic.events"), payloadCaptor.capture());
        assertThat(payloadCaptor.getAllValues()).anySatisfy(payload -> assertThat(payload).contains("\"eventType\":\"NEW\""));
        assertThat(payloadCaptor.getAllValues()).anySatisfy(payload -> assertThat(payload).contains("\"eventType\":\"UPDATE\""));
        assertThat(payloadCaptor.getAllValues()).anySatisfy(payload -> assertThat(payload).contains("\"eventType\":\"DELETE\""));
    }

    @Test
    void demoEventPublisherWrapsSerializationFailures() throws Exception {
        JmsTemplate jmsTemplate = mock(JmsTemplate.class);
        ObjectMapper objectMapper = mock(ObjectMapper.class);
        when(objectMapper.writeValueAsString(anyMap())).thenThrow(new JsonProcessingException("boom") { });
        DemoEventPublisher publisher = new DemoEventPublisher(jmsTemplate, objectMapper, "demo.topic.events");

        assertThatThrownBy(() -> publisher.publish(Map.of("eventType", "NEW")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Failed to serialize demo event");

        verifyNoInteractions(jmsTemplate);
    }

    @Test
    void enrichmentServiceEnrichesWhenEnabled() {
        EnrichmentService service = new EnrichmentService(true);

        EnrichedRecord enriched = service.enrichIfNeeded(command("CUST-1", true));

        assertThat(enriched.enrichedValue()).isEqualTo("enriched-CUST-1");
        assertThat(enriched.sourceEventId()).isEqualTo("evt-1");
    }

    @Test
    void enrichmentServiceSkipsEnrichmentWhenDisabled() {
        EnrichmentService service = new EnrichmentService(false);

        EnrichedRecord enriched = service.enrichIfNeeded(command("CUST-1", true));

        assertThat(enriched.enrichedValue()).isNull();
    }

    @Test
    void enrichmentServiceThrowsRetryableExceptionForConfiguredFailureKey() {
        EnrichmentService service = new EnrichmentService(true);

        assertThatThrownBy(() -> service.enrichIfNeeded(command("FAIL-ENRICH-1", true)))
                .isInstanceOf(RetryableProcessingException.class)
                .hasMessageContaining("FAIL-ENRICH-1");
    }

    @Test
    void retryableProcessingExceptionSupportsCauseConstructor() {
        IllegalStateException cause = new IllegalStateException("boom");

        RetryableProcessingException exception = new RetryableProcessingException("retry later", cause);

        assertThat(exception).hasMessage("retry later").hasCause(cause);
    }

    @Test
    void recordCommandFactoryBuildsCommandFromMqEvent() {
        RecordCommandFactory factory = new RecordCommandFactory();
        DomainChangeEvent event = new DomainChangeEvent(
                "evt-1",
                EventType.NEW,
                "CUST-1",
                Instant.parse("2026-04-21T00:00:00Z"),
                "CRM",
                Map.of("name", "Alice", "status", "ACTIVE", "enrich", true),
                "corr-1",
                "{}"
        );

        UpsertRecordCommand command = factory.fromEvent(event);

        assertThat(command.businessKey()).isEqualTo("CUST-1");
        assertThat(command.name()).isEqualTo("Alice");
        assertThat(command.status()).isEqualTo("ACTIVE");
        assertThat(command.enrich()).isTrue();
        assertThat(command.sourceType()).isEqualTo("MQ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"aggregateKey", "payload.name", "payload.status"})
    void recordCommandFactoryRejectsMissingMqFields(String missingField) {
        RecordCommandFactory factory = new RecordCommandFactory();
        Map<String, Object> payload = switch (missingField) {
            case "payload.name" -> Map.of("status", "ACTIVE");
            case "payload.status" -> Map.of("name", "Alice");
            default -> Map.of("name", "Alice", "status", "ACTIVE");
        };
        DomainChangeEvent event = new DomainChangeEvent(
                "evt-1",
                EventType.NEW,
                "aggregateKey".equals(missingField) ? " " : "CUST-1",
                Instant.now(),
                "CRM",
                payload,
                "corr-1",
                "{}"
        );

        assertThatThrownBy(() -> factory.fromEvent(event))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining(missingField);
    }

    @Test
    void recordCommandFactoryBuildsCommandFromCsv() {
        RecordCommandFactory factory = new RecordCommandFactory();
        CsvSeedRow row = new CsvSeedRow();
        row.setBusinessKey("CUST-2");
        row.setName("Bob");
        row.setStatus("INACTIVE");
        row.setEnrich(true);

        UpsertRecordCommand command = factory.fromCsv(row);

        assertThat(command.businessKey()).isEqualTo("CUST-2");
        assertThat(command.eventId()).isEqualTo("csv-CUST-2");
        assertThat(command.sourceType()).isEqualTo("CSV");
        assertThat(command.enrich()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"businessKey", "name", "status"})
    void recordCommandFactoryRejectsMissingCsvFields(String missingField) {
        RecordCommandFactory factory = new RecordCommandFactory();
        CsvSeedRow row = new CsvSeedRow();
        row.setBusinessKey("businessKey".equals(missingField) ? " " : "CUST-2");
        row.setName("name".equals(missingField) ? null : "Bob");
        row.setStatus("status".equals(missingField) ? "" : "ACTIVE");

        assertThatThrownBy(() -> factory.fromCsv(row))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("csv " + missingField);
    }

    @Test
    void recordIngestionServiceUpsertsAndAudits() {
        EnrichmentService enrichmentService = mock(EnrichmentService.class);
        RecordRepository recordRepository = mock(RecordRepository.class);
        ProcessingAuditService auditService = mock(ProcessingAuditService.class);
        ProcessingErrorRepository errorRepository = mock(ProcessingErrorRepository.class);
        RecordIngestionService service = new RecordIngestionService(
                enrichmentService, recordRepository, auditService, errorRepository);
        UpsertRecordCommand command = command("CUST-3", true);
        EnrichedRecord enriched = new EnrichedRecord("CUST-3", "Alice", "ACTIVE", "enriched-CUST-3", "evt-1", "corr-1", "MQ");
        when(enrichmentService.enrichIfNeeded(command)).thenReturn(enriched);

        service.upsert(command);

        verify(recordRepository).upsert(enriched);
        verify(auditService).recordSuccess("evt-1", "corr-1", "UPSERT");
    }

    @Test
    void recordIngestionServiceRecordsFailure() {
        EnrichmentService enrichmentService = mock(EnrichmentService.class);
        RecordRepository recordRepository = mock(RecordRepository.class);
        ProcessingAuditService auditService = mock(ProcessingAuditService.class);
        ProcessingErrorRepository errorRepository = mock(ProcessingErrorRepository.class);
        RecordIngestionService service = new RecordIngestionService(
                enrichmentService, recordRepository, auditService, errorRepository);

        service.recordFailure("evt-9", "corr-9", "MQ", "ValidationException", "bad payload", "{}");

        verify(errorRepository).save("evt-9", "corr-9", "MQ", "ValidationException", "bad payload", "{}");
        verify(auditService).recordFailure("evt-9", "corr-9", "UPSERT", "bad payload");
    }

    @Test
    void recordDeletionServiceDeletesAndAudits() {
        RecordRepository recordRepository = mock(RecordRepository.class);
        ProcessingAuditService auditService = mock(ProcessingAuditService.class);
        ProcessingErrorRepository errorRepository = mock(ProcessingErrorRepository.class);
        RecordDeletionService service = new RecordDeletionService(recordRepository, auditService, errorRepository);

        service.deleteByBusinessKey("CUST-4", "evt-4", "corr-4");

        verify(recordRepository).softDeleteByBusinessKey("CUST-4", "evt-4", "corr-4");
        verify(auditService).recordSuccess("evt-4", "corr-4", "DELETE");
    }

    @Test
    void recordDeletionServiceRecordsFailure() {
        RecordRepository recordRepository = mock(RecordRepository.class);
        ProcessingAuditService auditService = mock(ProcessingAuditService.class);
        ProcessingErrorRepository errorRepository = mock(ProcessingErrorRepository.class);
        RecordDeletionService service = new RecordDeletionService(recordRepository, auditService, errorRepository);

        service.recordFailure("evt-5", "corr-5", "MQ", "ValidationException", "bad delete", "{}");

        verify(errorRepository).save("evt-5", "corr-5", "MQ", "ValidationException", "bad delete", "{}");
        verify(auditService).recordFailure("evt-5", "corr-5", "DELETE", "bad delete");
    }

    private static UpsertRecordCommand command(String businessKey, boolean enrich) {
        return new UpsertRecordCommand(businessKey, "Alice", "ACTIVE", enrich, "evt-1", "corr-1", "MQ");
    }
}
