package com.example.mqdemo.domain.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class ProcessingErrorRepository {

    private final JdbcTemplate jdbcTemplate;

    private final RowMapper<ProcessingErrorView> rowMapper = (rs, rowNum) -> new ProcessingErrorView(
            rs.getLong("id"),
            rs.getString("event_id"),
            rs.getString("correlation_id"),
            rs.getString("source_type"),
            rs.getString("error_type"),
            rs.getString("error_message"),
            rs.getString("payload"),
            rs.getObject("created_at", java.time.OffsetDateTime.class)
    );

    public ProcessingErrorRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void save(String eventId,
                     String correlationId,
                     String sourceType,
                     String errorType,
                     String errorMessage,
                     String payload) {
        jdbcTemplate.update(
                """
                insert into processing_error (event_id, correlation_id, source_type, error_type, error_message, payload)
                values (?, ?, ?, ?, ?, ?)
                """,
                eventId,
                correlationId,
                sourceType,
                errorType,
                errorMessage,
                payload
        );
    }

    public List<ProcessingErrorView> findAll() {
        return jdbcTemplate.query(
                "select * from processing_error order by created_at desc",
                rowMapper
        );
    }
}
