package com.campaignops.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.campaignops.campaign.Campaign;
import com.campaignops.campaign.Priority;
import com.campaignops.campaign.Region;
import com.campaignops.user.Role;
import com.campaignops.user.User;

class WorkflowPolicyTest {

    private final WorkflowPolicy policy = new WorkflowPolicy(new CampaignStateMachine());

    private final User alice = new User("alice", "x", "Alice", "a@x", Set.of(Role.REQUESTER), Set.of());
    private final User bob = new User("bob", "x", "Bob", "b@x", Set.of(Role.REQUESTER, Role.APPROVER), Set.of("MARKETING"));
    private final User carol = new User("carol", "x", "Carol", "c@x", Set.of(Role.APPROVER), Set.of("FINANCE"));
    private final User admin = new User("admin", "x", "Admin", "ad@x", Set.of(Role.ADMIN), Set.of());

    @Test
    void ownerCanSubmitDraftButOthersCannot() {
        Campaign draft = campaign(alice);
        assertThat(policy.availableActions(draft, alice, List.of()))
                .containsExactlyInAnyOrder(WorkflowAction.SUBMIT, WorkflowAction.CANCEL);
        assertThat(policy.availableActions(draft, bob, List.of())).isEmpty();
        assertThat(policy.availableActions(draft, admin, List.of())).containsExactly(WorkflowAction.CANCEL);
        assertThat(policy.canEdit(draft, alice)).isTrue();
        assertThat(policy.canEdit(draft, admin)).isFalse();
    }

    @Test
    void onlyMembersOfAnActiveGroupMayDecide() {
        Campaign submitted = campaign(alice);
        submitted.markSubmitted();
        List<ApprovalTask> active = List.of(new ApprovalTask(submitted, 1, 1, "MARKETING", "Marketing"));

        assertThat(policy.availableActions(submitted, bob, active))
                .containsExactlyInAnyOrder(WorkflowAction.APPROVE, WorkflowAction.REJECT);
        assertThat(policy.denialReason(WorkflowAction.APPROVE, submitted, carol, active))
                .contains("is currently assigned to your groups");
    }

    @Test
    void approversCannotDecideTheirOwnCampaign() {
        Campaign own = campaign(bob);
        own.markSubmitted();
        List<ApprovalTask> active = List.of(new ApprovalTask(own, 1, 1, "MARKETING", "Marketing"));

        assertThat(policy.denialReason(WorkflowAction.APPROVE, own, bob, active))
                .isEqualTo("You cannot approve or reject your own campaign");
        assertThat(policy.availableActions(own, bob, active)).containsExactly(WorkflowAction.CANCEL);
    }

    @Test
    void adminCanOperateApprovedCampaignsOnBehalfOfTheOwner() {
        Campaign approved = campaign(alice);
        approved.markSubmitted();
        approved.markApproved();
        assertThat(policy.availableActions(approved, admin, List.of()))
                .containsExactlyInAnyOrder(WorkflowAction.START, WorkflowAction.CANCEL);
        assertThat(policy.availableActions(approved, carol, List.of())).isEmpty();
    }

    private static Campaign campaign(User owner) {
        Campaign c = new Campaign(owner);
        c.updateDetails("Test", null, "EMAIL", BigDecimal.TEN, Region.NA, Priority.LOW,
                LocalDate.now(), LocalDate.now().plusDays(1), Map.of());
        return c;
    }
}
