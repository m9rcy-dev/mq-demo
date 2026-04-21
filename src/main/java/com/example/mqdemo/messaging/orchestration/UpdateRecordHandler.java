package com.example.mqdemo.messaging.orchestration;

import com.example.mqdemo.application.RecordCommandFactory;
import com.example.mqdemo.application.RecordIngestionService;
import com.example.mqdemo.messaging.model.DomainChangeEvent;
import com.example.mqdemo.messaging.model.EventType;
import org.springframework.stereotype.Component;

@Component
public class UpdateRecordHandler implements DomainEventHandler {

    private final RecordCommandFactory commandFactory;
    private final RecordIngestionService recordIngestionService;

    public UpdateRecordHandler(RecordCommandFactory commandFactory,
                               RecordIngestionService recordIngestionService) {
        this.commandFactory = commandFactory;
        this.recordIngestionService = recordIngestionService;
    }

    @Override
    public EventType supports() {
        return EventType.UPDATE;
    }

    @Override
    public void handle(DomainChangeEvent event) {
        recordIngestionService.upsert(commandFactory.fromEvent(event));
    }
}
