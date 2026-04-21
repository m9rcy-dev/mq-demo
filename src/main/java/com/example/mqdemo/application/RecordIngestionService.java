package com.example.mqdemo.application;

import com.example.mqdemo.domain.repository.ProcessingErrorRepository;
import com.example.mqdemo.domain.repository.RecordRepository;
import com.example.mqdemo.support.audit.ProcessingAuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecordIngestionService {

    private final EnrichmentService enrichmentService;
    private final RecordRepository recordRepository;
    private final ProcessingAuditService processingAuditService;
    private final ProcessingErrorRepository processingErrorRepository;

    public RecordIngestionService(EnrichmentService enrichmentService,
                                  RecordRepository recordRepository,
                                  ProcessingAuditService processingAuditService,
                                  ProcessingErrorRepository processingErrorRepository) {
        this.enrichmentService = enrichmentService;
        this.recordRepository = recordRepository;
        this.processingAuditService = processingAuditService;
        this.processingErrorRepository = processingErrorRepository;
    }

    @Transactional
    public void upsert(UpsertRecordCommand command) {
        EnrichedRecord enriched = enrichmentService.enrichIfNeeded(command);
        recordRepository.upsert(enriched);
        processingAuditService.recordSuccess(command.eventId(), command.correlationId(), "UPSERT");
    }

    public void recordFailure(String eventId,
                              String correlationId,
                              String sourceType,
                              String errorType,
                              String errorMessage,
                              String payload) {
        processingErrorRepository.save(eventId, correlationId, sourceType, errorType, errorMessage, payload);
        processingAuditService.recordFailure(eventId, correlationId, "UPSERT", errorMessage);
    }
}
