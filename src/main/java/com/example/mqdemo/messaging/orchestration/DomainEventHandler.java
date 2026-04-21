package com.example.mqdemo.messaging.orchestration;

import com.example.mqdemo.messaging.model.DomainChangeEvent;
import com.example.mqdemo.messaging.model.EventType;

public interface DomainEventHandler {
    EventType supports();
    void handle(DomainChangeEvent event);
}
