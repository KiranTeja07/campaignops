package com.campaignops.events;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.campaignops.notification.NotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Broker-less delivery for local development and tests: hands events straight to the notification handler. */
@Component
@ConditionalOnProperty(prefix = "app.messaging", name = "mode", havingValue = "IN_PROCESS", matchIfMissing = true)
public class InProcessEventPublisher implements EventPublisher {

    private final NotificationService notifications;
    private final ObjectMapper objectMapper;

    public InProcessEventPublisher(NotificationService notifications, ObjectMapper objectMapper) {
        this.notifications = notifications;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publish(OutboxEvent event) throws Exception {
        notifications.handle(objectMapper.readValue(event.getPayload(), WorkflowEvent.class));
    }
}
