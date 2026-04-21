package com.example.mqdemo.messaging.orchestration;

import com.example.mqdemo.messaging.model.DomainChangeEvent;
import com.example.mqdemo.messaging.model.EventType;
import com.example.mqdemo.support.exception.NonRetryableProcessingException;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class EventOrchestrator {

    private final Map<EventType, DomainEventHandler> handlers;

    public EventOrchestrator(List<DomainEventHandler> handlerList) {
        this.handlers = new EnumMap<>(EventType.class);
        for (DomainEventHandler handler : handlerList) {
            this.handlers.put(handler.supports(), handler);
        }
    }

    public void route(DomainChangeEvent event) {
        DomainEventHandler handler = handlers.get(event.eventType());
        if (handler == null) {
            throw new NonRetryableProcessingException("No handler configured for eventType=" + event.eventType());
        }
        handler.handle(event);
    }
}
