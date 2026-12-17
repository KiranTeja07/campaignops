package com.campaignops.events;

import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.stereotype.Component;
import org.springframework.util.backoff.FixedBackOff;

import com.campaignops.config.AppProperties;
import com.campaignops.notification.NotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Kafka wiring, active only with {@code app.messaging.mode=KAFKA}. The outbox relay produces to
 * {@code campaign.workflow.events}; the notification consumer retries 3 times and then parks the
 * record on {@code campaign.workflow.events.DLT}.
 */
@Configuration
@ConditionalOnProperty(prefix = "app.messaging", name = "mode", havingValue = "KAFKA")
public class KafkaMessagingConfig {

    @Bean
    NewTopic workflowEventsTopic(AppProperties props) {
        AppProperties.Messaging m = props.messaging();
        return TopicBuilder.name(m.topic()).partitions(m.partitions()).replicas(m.replicationFactor()).build();
    }

    @Bean
    NewTopic workflowEventsDeadLetterTopic(AppProperties props) {
        AppProperties.Messaging m = props.messaging();
        return TopicBuilder.name(m.topic() + ".DLT").partitions(1).replicas(m.replicationFactor()).build();
    }

    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        return new DefaultErrorHandler(new DeadLetterPublishingRecoverer(template), new FixedBackOff(1000L, 3));
    }

    @Component
    @ConditionalOnProperty(prefix = "app.messaging", name = "mode", havingValue = "KAFKA")
    static class KafkaEventPublisher implements EventPublisher {

        private final KafkaTemplate<String, String> kafka;
        private final String topic;

        KafkaEventPublisher(KafkaTemplate<String, String> kafka, AppProperties props) {
            this.kafka = kafka;
            this.topic = props.messaging().topic();
        }

        @Override
        public void publish(OutboxEvent event) throws Exception {
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, event.getAggregateId(), event.getPayload());
            record.headers().add("eventType", event.getEventType().getBytes());
            record.headers().add("eventId", event.getId().toString().getBytes());
            kafka.send(record).get(10, TimeUnit.SECONDS);
        }
    }

    @Component
    @ConditionalOnProperty(prefix = "app.messaging", name = "mode", havingValue = "KAFKA")
    static class WorkflowEventConsumer {

        private static final Logger log = LoggerFactory.getLogger(WorkflowEventConsumer.class);

        private final NotificationService notifications;
        private final ObjectMapper objectMapper;

        WorkflowEventConsumer(NotificationService notifications, ObjectMapper objectMapper) {
            this.notifications = notifications;
            this.objectMapper = objectMapper;
        }

        @KafkaListener(topics = "${app.messaging.topic}", groupId = "${spring.kafka.consumer.group-id}")
        void onEvent(String payload) throws Exception {
            WorkflowEvent event = objectMapper.readValue(payload, WorkflowEvent.class);
            log.debug("Consumed {} for campaign {}", event.type(), event.campaignId());
            notifications.handle(event);
        }
    }
}
