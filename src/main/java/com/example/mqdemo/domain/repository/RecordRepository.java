package com.example.mqdemo.domain.repository;

import com.example.mqdemo.application.EnrichedRecord;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class RecordRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    private final RowMapper<CustomerRecordView> rowMapper = (rs, rowNum) -> new CustomerRecordView(
            rs.getString("business_key"),
            rs.getString("name"),
            rs.getString("status"),
            rs.getString("enriched_value"),
            rs.getBoolean("deleted"),
            rs.getString("source_event_id"),
            rs.getString("source_type"),
            rs.getString("correlation_id"),
            rs.getObject("created_at", java.time.OffsetDateTime.class),
            rs.getObject("updated_at", java.time.OffsetDateTime.class)
    );

    public RecordRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void upsert(EnrichedRecord record) {
        String sql = """
                insert into customer_record (
                    business_key,
                    name,
                    status,
                    enriched_value,
                    deleted,
                    source_event_id,
                    source_type,
                    correlation_id,
                    created_at,
                    updated_at
                ) values (
                    :businessKey,
                    :name,
                    :status,
                    :enrichedValue,
                    false,
                    :sourceEventId,
                    :sourceType,
                    :correlationId,
                    now(),
                    now()
                )
                on conflict (business_key)
                do update set
                    name = excluded.name,
                    status = excluded.status,
                    enriched_value = excluded.enriched_value,
                    deleted = false,
                    source_event_id = excluded.source_event_id,
                    source_type = excluded.source_type,
                    correlation_id = excluded.correlation_id,
                    updated_at = now()
                """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("businessKey", record.businessKey())
                .addValue("name", record.name())
                .addValue("status", record.status())
                .addValue("enrichedValue", record.enrichedValue())
                .addValue("sourceEventId", record.sourceEventId())
                .addValue("sourceType", record.sourceType())
                .addValue("correlationId", record.correlationId());

        jdbcTemplate.update(sql, params);
    }

    public void softDeleteByBusinessKey(String businessKey, String sourceEventId, String correlationId) {
        String sql = """
                update customer_record
                   set deleted = true,
                       source_event_id = :sourceEventId,
                       correlation_id = :correlationId,
                       updated_at = now()
                 where business_key = :businessKey
                """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("businessKey", businessKey)
                .addValue("sourceEventId", sourceEventId)
                .addValue("correlationId", correlationId);

        jdbcTemplate.update(sql, params);
    }

    public List<CustomerRecordView> findAll() {
        return jdbcTemplate.getJdbcTemplate().query(
                "select * from customer_record order by business_key",
                rowMapper
        );
    }
}
