package com.example.mqdemo.support.audit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ProcessingAuditService {

    private final JdbcTemplate jdbcTemplate;

    public ProcessingAuditService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void recordSuccess(String eventId, String correlationId, String action) {
        jdbcTemplate.update(
                """
                insert into processing_audit (event_id, correlation_id, action, outcome, details)
                values (?, ?, ?, ?, ?)
                """,
                eventId,
                correlationId,
                action,
                "SUCCESS",
                null
        );
    }

    public void recordFailure(String eventId, String correlationId, String action, String details) {
        jdbcTemplate.update(
                """
                insert into processing_audit (event_id, correlation_id, action, outcome, details)
                values (?, ?, ?, ?, ?)
                """,
                eventId,
                correlationId,
                action,
                "FAILURE",
                details
        );
    }
}
