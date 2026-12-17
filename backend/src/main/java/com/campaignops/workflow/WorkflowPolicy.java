package com.campaignops.workflow;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.campaignops.campaign.Campaign;
import com.campaignops.campaign.CampaignStatus;
import com.campaignops.user.Role;
import com.campaignops.user.User;

/**
 * Who may perform which workflow action. Approvers can never decide their own campaign
 * (segregation of duties), and only members of a group with an active task can decide it.
 */
@Component
public class WorkflowPolicy {

    private final CampaignStateMachine stateMachine;

    public WorkflowPolicy(CampaignStateMachine stateMachine) {
        this.stateMachine = stateMachine;
    }

    public boolean isPermitted(WorkflowAction action, Campaign campaign, User user, Collection<ApprovalTask> activeTasks) {
        return denialReason(action, campaign, user, activeTasks) == null;
    }

    /** Returns why the user may not perform the action, or {@code null} if they may. */
    public String denialReason(WorkflowAction action, Campaign campaign, User user, Collection<ApprovalTask> activeTasks) {
        boolean owner = campaign.isOwnedBy(user.getUsername());
        boolean admin = user.hasRole(Role.ADMIN);
        return switch (action) {
            case SUBMIT, REOPEN -> owner ? null : "Only the campaign owner can " + action;
            case START, UPDATE_PROGRESS, COMPLETE, CANCEL ->
                    owner || admin ? null : "Only the campaign owner or an admin can " + action;
            case APPROVE, REJECT -> {
                if (owner) {
                    yield "You cannot approve or reject your own campaign";
                }
                boolean assigned = activeTasks.stream().anyMatch(t -> user.isApproverFor(t.getApproverGroup()));
                yield assigned ? null : "No approval for this campaign is currently assigned to your groups";
            }
        };
    }

    public Set<WorkflowAction> availableActions(Campaign campaign, User user, Collection<ApprovalTask> activeTasks) {
        Set<WorkflowAction> actions = EnumSet.noneOf(WorkflowAction.class);
        for (WorkflowAction action : WorkflowAction.values()) {
            if (stateMachine.canApply(campaign.getStatus(), action) && isPermitted(action, campaign, user, activeTasks)) {
                actions.add(action);
            }
        }
        return actions;
    }

    public boolean canEdit(Campaign campaign, User user) {
        return campaign.getStatus() == CampaignStatus.DRAFT && campaign.isOwnedBy(user.getUsername());
    }
}
