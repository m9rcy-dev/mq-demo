package com.example.mqdemo.messaging.orchestration;

import com.example.mqdemo.application.RecordDeletionService;
import com.example.mqdemo.messaging.model.DomainChangeEvent;
import com.example.mqdemo.messaging.model.EventType;
import com.example.mqdemo.support.exception.ValidationException;
import org.springframework.stereotype.Component;

@Component
public class DeleteRecordHandler implements DomainEventHandler {

    private final RecordDeletionService recordDeletionService;

    public DeleteRecordHandler(RecordDeletionService recordDeletionService) {
        this.recordDeletionService = recordDeletionService;
    }

    @Override
    public EventType supports() {
        return EventType.DELETE;
    }

    @Override
    public void handle(DomainChangeEvent event) {
        if (event.aggregateKey() == null || event.aggregateKey().isBlank()) {
            throw new ValidationException("aggregateKey is required for DELETE event");
        }
        recordDeletionService.deleteByBusinessKey(event.aggregateKey(), event.eventId(), event.correlationId());
    }
}
