package com.campaignops.events;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class OutboxService {

    private final OutboxRepository outbox;
    private final ObjectMapper objectMapper;

    public OutboxService(OutboxRepository outbox, ObjectMapper objectMapper) {
        this.outbox = outbox;
        this.objectMapper = objectMapper;
    }

    /**
     * Stores the event in the same transaction as the state change, so an event is published
     * if and only if the change commits (no dual-write between the database and Kafka).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(WorkflowEvent event) {
        try {
            outbox.save(new OutboxEvent(event.eventId(), "Campaign", String.valueOf(event.campaignId()),
                    event.type().name(), objectMapper.writeValueAsString(event)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise workflow event", e);
        }
    }
}
