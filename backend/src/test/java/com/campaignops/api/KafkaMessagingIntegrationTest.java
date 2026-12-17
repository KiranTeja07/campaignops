package com.campaignops.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.TestPropertySource;

import com.campaignops.events.EventPublisher;
import com.campaignops.events.OutboxRelay;
import com.campaignops.notification.Notification;
import com.campaignops.notification.NotificationRepository;
import com.campaignops.support.IntegrationTestSupport;

/** End-to-end through a real (embedded) Kafka broker: outbox relay -> topic -> consumer group -> notifications. */
@EmbeddedKafka(partitions = 1, kraft = true, bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@TestPropertySource(properties = {
        "app.messaging.mode=KAFKA",
        "spring.datasource.url=jdbc:h2:mem:kafka-it;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1"
})
class KafkaMessagingIntegrationTest extends IntegrationTestSupport {

    @Autowired
    OutboxRelay relay;

    @Autowired
    EventPublisher publisher;

    @Autowired
    NotificationRepository notifications;

    @Test
    void workflowEventsTravelThroughKafkaToTheNotificationConsumer() throws Exception {
        assertThat(publisher.getClass().getSimpleName()).isEqualTo("KafkaEventPublisher");

        long id = createCampaign("alice", "EMAIL", 4_000, "NA", "LOW");
        transition("alice", id, "SUBMIT", null).andExpect(status().isOk());
        relay.publishPending();

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(notifications.findByCampaignIdOrderByIdAsc(id))
                        .extracting(Notification::getRecipient)
                        .containsExactlyInAnyOrder("bob", "maria"));
        assertThat(relay.backlog()).isZero();
    }
}
