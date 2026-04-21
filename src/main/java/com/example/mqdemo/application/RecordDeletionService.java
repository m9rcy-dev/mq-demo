package com.example.mqdemo.application;

import com.example.mqdemo.domain.repository.ProcessingErrorRepository;
import com.example.mqdemo.domain.repository.RecordRepository;
import com.example.mqdemo.support.audit.ProcessingAuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecordDeletionService {

    private final RecordRepository recordRepository;
    private final ProcessingAuditService processingAuditService;
    private final ProcessingErrorRepository processingErrorRepository;

    public RecordDeletionService(RecordRepository recordRepository,
                                 ProcessingAuditService processingAuditService,
                                 ProcessingErrorRepository processingErrorRepository) {
        this.recordRepository = recordRepository;
        this.processingAuditService = processingAuditService;
        this.processingErrorRepository = processingErrorRepository;
    }

    @Transactional
    public void deleteByBusinessKey(String businessKey, String eventId, String correlationId) {
        recordRepository.softDeleteByBusinessKey(businessKey, eventId, correlationId);
        processingAuditService.recordSuccess(eventId, correlationId, "DELETE");
    }

    public void recordFailure(String eventId,
                              String correlationId,
                              String sourceType,
                              String errorType,
                              String errorMessage,
                              String payload) {
        processingErrorRepository.save(eventId, correlationId, sourceType, errorType, errorMessage, payload);
        processingAuditService.recordFailure(eventId, correlationId, "DELETE", errorMessage);
    }
}
