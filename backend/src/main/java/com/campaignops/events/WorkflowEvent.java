package com.campaignops.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.campaignops.campaign.CampaignStatus;

/**
 * A campaign moved between workflow stages. Published to Kafka (key = campaignId, so events for one
 * campaign stay ordered) and consumed by the notification service.
 *
 * @param targetGroups      approver groups whose approval became active as a result of this event
 * @param stakeholderGroups approver groups that already approved in the current round
 */
public record WorkflowEvent(
        UUID eventId,
        WorkflowEventType type,
        Long campaignId,
        String reference,
        String title,
        CampaignStatus fromStatus,
        CampaignStatus toStatus,
        String actor,
        String owner,
        List<String> targetGroups,
        List<String> stakeholderGroups,
        String comment,
        Instant occurredAt) {

    public WorkflowEvent {
        targetGroups = targetGroups == null ? List.of() : List.copyOf(targetGroups);
        stakeholderGroups = stakeholderGroups == null ? List.of() : List.copyOf(stakeholderGroups);
    }
}
