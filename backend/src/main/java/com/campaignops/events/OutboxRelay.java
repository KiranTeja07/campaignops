package com.campaignops.events;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.campaignops.config.AppProperties;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * Publishes committed outbox events in creation order. Delivery is at-least-once: if a publish
 * succeeds but marking it fails, the event is sent again, so consumers must be idempotent.
 * A failed publish stops the batch to preserve ordering; the next run retries it.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final EventPublisher publisher;
    private final int batchSize;
    private final Counter published;
    private final Counter failed;
    private final Timer lag;

    public OutboxRelay(OutboxRepository outbox, EventPublisher publisher, AppProperties props, MeterRegistry meters) {
        this.outbox = outbox;
        this.publisher = publisher;
        this.batchSize = props.outbox().batchSize();
        this.published = meters.counter("campaignops.outbox.published");
        this.failed = meters.counter("campaignops.outbox.failed");
        this.lag = meters.timer("campaignops.outbox.lag");
    }

    public synchronized int publishPending() {
        List<OutboxEvent> batch = outbox.findUnpublished(PageRequest.of(0, batchSize));
        int count = 0;
        for (OutboxEvent event : batch) {
            try {
                publisher.publish(event);
                event.markPublished();
                outbox.save(event);
                published.increment();
                lag.record(Duration.between(event.getCreatedAt(), Instant.now()));
                count++;
            } catch (Exception e) {
                event.markFailed(e.getMessage());
                outbox.save(event);
                failed.increment();
                log.warn("Outbox publish failed for event {} (attempt {}): {}",
                        event.getId(), event.getAttempts(), e.getMessage());
                break;
            }
        }
        return count;
    }

    public long backlog() {
        return outbox.countByPublishedAtIsNull();
    }
}
