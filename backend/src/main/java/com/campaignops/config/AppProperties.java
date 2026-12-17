package com.campaignops.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Messaging messaging,
        Outbox outbox,
        Security security,
        Cors cors,
        Seed seed) {

    public enum MessagingMode { IN_PROCESS, KAFKA }

    public record Messaging(
            @DefaultValue("IN_PROCESS") MessagingMode mode,
            @DefaultValue("campaign.workflow.events") String topic,
            @DefaultValue("3") int partitions,
            @DefaultValue("1") short replicationFactor) {
    }

    public record Outbox(
            @DefaultValue("true") boolean relayEnabled,
            @DefaultValue("250") long relayIntervalMs,
            @DefaultValue("100") int batchSize) {
    }

    public record Security(
            String jwtSecret,
            @DefaultValue("480") long tokenTtlMinutes) {
    }

    public record Cors(@DefaultValue("http://localhost:4200") List<String> allowedOrigins) {
    }

    public record Seed(@DefaultValue("true") boolean enabled) {
    }
}
