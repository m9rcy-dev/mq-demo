package com.example.mqdemo;

import com.example.mqdemo.domain.repository.CustomerRecordView;
import com.example.mqdemo.domain.repository.ProcessingErrorView;
import com.example.mqdemo.domain.repository.ProcessingErrorRepository;
import com.example.mqdemo.domain.repository.RecordRepository;
import com.example.mqdemo.messaging.listener.MqChangeEventListener;
import com.example.mqdemo.support.audit.ProcessingAuditService;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

@SpringBootTest
@Testcontainers
class MqFlowIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("mqdemo")
            .withUsername("mqdemo")
            .withPassword("mqdemo");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.jms.listener.auto-startup", () -> "false");
        registry.add("spring.batch.job.enabled", () -> "false");
    }

    @Autowired
    private MqChangeEventListener listener;

    @Autowired
    private RecordRepository recordRepository;

    @Autowired
    private ProcessingErrorRepository processingErrorRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @SpyBean
    private ProcessingAuditService processingAuditService;

    @MockBean
    private ConnectionFactory connectionFactory;

    @BeforeEach
    void setUp() {
        reset(processingAuditService);
        jdbcTemplate.execute("truncate table processing_error, processing_audit, customer_record restart identity cascade");
    }

    @Test
    void rollsBackDatabaseOnFailureThenSucceedsOnRedelivery() throws Exception {
        AtomicBoolean failOnce = new AtomicBoolean(true);
        doAnswer(invocation -> {
            if (failOnce.getAndSet(false)) {
                throw new IllegalStateException("audit unavailable");
            }
            return invocation.callRealMethod();
        }).when(processingAuditService).recordSuccess(eq("evt-redelivery"), eq("corr-redelivery"), eq("UPSERT"));

        assertThatThrownBy(() -> listener.onMessage(newEventJson("evt-redelivery", "CUST-ROLLBACK"), message("ID:1", "corr-redelivery")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("audit unavailable");

        assertThat(recordRepository.findAll()).isEmpty();
        assertThat(processingErrorRepository.findAll()).isEmpty();
        assertThat(auditRows()).isEmpty();

        listener.onMessage(newEventJson("evt-redelivery", "CUST-ROLLBACK"), message("ID:1", "corr-redelivery"));

        List<CustomerRecordView> records = recordRepository.findAll();
        assertThat(records).hasSize(1);
        assertThat(records.getFirst().businessKey()).isEqualTo("CUST-ROLLBACK");
        assertThat(records.getFirst().deleted()).isFalse();
        assertThat(auditRows()).singleElement().satisfies(row -> {
            assertThat(row).containsEntry("action", "UPSERT");
            assertThat(row).containsEntry("outcome", "SUCCESS");
        });
        assertThat(processingErrorRepository.findAll()).isEmpty();
    }

    @Test
    void storesNonRetryableDeleteFailuresWithoutPersistingPartialState() throws Exception {
        listener.onMessage("""
                {
                  "eventId": "evt-delete-bad",
                  "eventType": "DELETE",
                  "eventTime": "2026-04-21T08:30:00Z",
                  "sourceSystem": "CRM",
                  "payload": {}
                }
                """, message("ID:2", "corr-delete"));

        assertThat(recordRepository.findAll()).isEmpty();
        List<ProcessingErrorView> errors = processingErrorRepository.findAll();
        assertThat(errors).hasSize(1);
        assertThat(errors.getFirst().eventId()).isEqualTo("evt-delete-bad");
        assertThat(errors.getFirst().errorType()).isEqualTo("ValidationException");
        assertThat(errors.getFirst().errorMessage()).contains("aggregateKey is required");
        assertThat(auditRows()).singleElement().satisfies(row -> {
            assertThat(row).containsEntry("action", "DELETE");
            assertThat(row).containsEntry("outcome", "FAILURE");
        });
    }

    @Test
    void upsertAndDeleteFlowTouchesRepositoriesAndAuditTables() throws Exception {
        listener.onMessage(newEventJson("evt-new", "CUST-DELETE"), message("ID:3", "corr-3"));
        listener.onMessage("""
                {
                  "eventId": "evt-delete",
                  "eventType": "DELETE",
                  "aggregateKey": "CUST-DELETE",
                  "eventTime": "2026-04-21T08:30:00Z",
                  "sourceSystem": "CRM",
                  "payload": {}
                }
                """, message("ID:4", "corr-4"));

        List<CustomerRecordView> records = recordRepository.findAll();
        assertThat(records).hasSize(1);
        assertThat(records.getFirst().businessKey()).isEqualTo("CUST-DELETE");
        assertThat(records.getFirst().deleted()).isTrue();
        assertThat(records.getFirst().sourceEventId()).isEqualTo("evt-delete");
        assertThat(auditRows()).hasSize(2);
    }

    private List<Map<String, Object>> auditRows() {
        return jdbcTemplate.queryForList("select action, outcome, details from processing_audit order by id");
    }

    private static Message message(String id, String correlationId) throws Exception {
        Message message = mock(Message.class);
        when(message.getJMSMessageID()).thenReturn(id);
        when(message.getJMSCorrelationID()).thenReturn(correlationId);
        return message;
    }

    private static String newEventJson(String eventId, String businessKey) {
        return """
                {
                  "eventId": "%s",
                  "eventType": "NEW",
                  "aggregateKey": "%s",
                  "eventTime": "2026-04-21T08:30:00Z",
                  "sourceSystem": "CRM",
                  "payload": {
                    "name": "Alice",
                    "status": "ACTIVE",
                    "enrich": false
                  }
                }
                """.formatted(eventId, businessKey);
    }
}
