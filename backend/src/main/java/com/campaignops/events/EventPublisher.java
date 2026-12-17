package com.campaignops.events;

/** Delivers an outbox event to its consumers. Throwing leaves the event unpublished for retry. */
public interface EventPublisher {

    void publish(OutboxEvent event) throws Exception;
}
