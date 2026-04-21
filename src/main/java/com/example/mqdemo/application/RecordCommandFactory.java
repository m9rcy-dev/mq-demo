package com.example.mqdemo.application;

import com.example.mqdemo.batch.CsvSeedRow;
import com.example.mqdemo.messaging.model.DomainChangeEvent;
import com.example.mqdemo.support.exception.ValidationException;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class RecordCommandFactory {

    public UpsertRecordCommand fromEvent(DomainChangeEvent event) {
        Map<String, Object> payload = event.payload();
        String businessKey = require(event.aggregateKey(), "aggregateKey is required");
        String name = require(asString(payload.get("name")), "payload.name is required");
        String status = require(asString(payload.get("status")), "payload.status is required");
        boolean enrich = Boolean.parseBoolean(asString(payload.getOrDefault("enrich", false)));

        return new UpsertRecordCommand(
                businessKey,
                name,
                status,
                enrich,
                event.eventId(),
                event.correlationId(),
                "MQ"
        );
    }

    public UpsertRecordCommand fromCsv(CsvSeedRow row) {
        String businessKey = require(row.getBusinessKey(), "csv businessKey is required");
        String name = require(row.getName(), "csv name is required");
        String status = require(row.getStatus(), "csv status is required");

        return new UpsertRecordCommand(
                businessKey,
                name,
                status,
                row.isEnrich(),
                "csv-" + businessKey,
                "csv-" + businessKey,
                "CSV"
        );
    }

    private String require(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(message);
        }
        return value;
    }

    private String asString(Object value) {
        return value == null ? null : value.toString();
    }
}
