package com.example.mqdemo.application;

import com.example.mqdemo.support.exception.RetryableProcessingException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;

@Service
public class EnrichmentService {

    private final boolean enrichmentEnabled;

    public EnrichmentService(@Value("${app.enrichment.enabled:true}") boolean enrichmentEnabled) {
        this.enrichmentEnabled = enrichmentEnabled;
    }

    @Retryable(
            retryFor = RetryableProcessingException.class,
            maxAttempts = 3,
            backoff = @Backoff(delay = 500, multiplier = 2.0)
    )
    public EnrichedRecord enrichIfNeeded(UpsertRecordCommand command) {
        String enrichedValue = null;
        if (enrichmentEnabled && command.enrich()) {
            if (command.businessKey().startsWith("FAIL-ENRICH")) {
                throw new RetryableProcessingException("Simulated enrichment failure for " + command.businessKey());
            }
            enrichedValue = "enriched-" + command.businessKey();
        }

        return new EnrichedRecord(
                command.businessKey(),
                command.name(),
                command.status(),
                enrichedValue,
                command.eventId(),
                command.correlationId(),
                command.sourceType()
        );
    }
}
