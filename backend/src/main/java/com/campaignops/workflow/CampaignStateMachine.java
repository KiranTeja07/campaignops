package com.campaignops.workflow;

import static com.campaignops.campaign.CampaignStatus.APPROVED;
import static com.campaignops.campaign.CampaignStatus.DRAFT;
import static com.campaignops.campaign.CampaignStatus.IN_PROGRESS;
import static com.campaignops.campaign.CampaignStatus.REJECTED;
import static com.campaignops.campaign.CampaignStatus.SUBMITTED;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.campaignops.campaign.CampaignStatus;
import com.campaignops.common.InvalidTransitionException;

/**
 * Which actions are legal from which status:
 * <pre>
 * DRAFT --SUBMIT--> SUBMITTED --APPROVE (last approval)--> APPROVED --START--> IN_PROGRESS --COMPLETE--> COMPLETED
 *                   SUBMITTED --REJECT--> REJECTED --REOPEN--> DRAFT
 * DRAFT | SUBMITTED | APPROVED | IN_PROGRESS --CANCEL--> CANCELLED
 * </pre>
 */
@Component
public class CampaignStateMachine {

    private static final Map<WorkflowAction, Set<CampaignStatus>> ALLOWED_FROM = new EnumMap<>(WorkflowAction.class);

    static {
        ALLOWED_FROM.put(WorkflowAction.SUBMIT, EnumSet.of(DRAFT));
        ALLOWED_FROM.put(WorkflowAction.APPROVE, EnumSet.of(SUBMITTED));
        ALLOWED_FROM.put(WorkflowAction.REJECT, EnumSet.of(SUBMITTED));
        ALLOWED_FROM.put(WorkflowAction.REOPEN, EnumSet.of(REJECTED));
        ALLOWED_FROM.put(WorkflowAction.START, EnumSet.of(APPROVED));
        ALLOWED_FROM.put(WorkflowAction.UPDATE_PROGRESS, EnumSet.of(IN_PROGRESS));
        ALLOWED_FROM.put(WorkflowAction.COMPLETE, EnumSet.of(IN_PROGRESS));
        ALLOWED_FROM.put(WorkflowAction.CANCEL, EnumSet.of(DRAFT, SUBMITTED, APPROVED, IN_PROGRESS));
    }

    public boolean canApply(CampaignStatus status, WorkflowAction action) {
        return ALLOWED_FROM.get(action).contains(status);
    }

    public void assertCanApply(CampaignStatus status, WorkflowAction action) {
        if (!canApply(status, action)) {
            throw new InvalidTransitionException(
                    "Cannot " + action + " a campaign in status " + status
                            + " (allowed from " + ALLOWED_FROM.get(action) + ")");
        }
    }
}
