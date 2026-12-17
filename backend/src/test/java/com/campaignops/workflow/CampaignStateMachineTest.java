package com.campaignops.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.campaignops.campaign.CampaignStatus;
import com.campaignops.common.InvalidTransitionException;

class CampaignStateMachineTest {

    private final CampaignStateMachine machine = new CampaignStateMachine();

    private static final Map<WorkflowAction, Set<CampaignStatus>> EXPECTED = Map.of(
            WorkflowAction.SUBMIT, EnumSet.of(CampaignStatus.DRAFT),
            WorkflowAction.APPROVE, EnumSet.of(CampaignStatus.SUBMITTED),
            WorkflowAction.REJECT, EnumSet.of(CampaignStatus.SUBMITTED),
            WorkflowAction.REOPEN, EnumSet.of(CampaignStatus.REJECTED),
            WorkflowAction.START, EnumSet.of(CampaignStatus.APPROVED),
            WorkflowAction.UPDATE_PROGRESS, EnumSet.of(CampaignStatus.IN_PROGRESS),
            WorkflowAction.COMPLETE, EnumSet.of(CampaignStatus.IN_PROGRESS),
            WorkflowAction.CANCEL, EnumSet.of(CampaignStatus.DRAFT, CampaignStatus.SUBMITTED,
                    CampaignStatus.APPROVED, CampaignStatus.IN_PROGRESS));

    @Test
    void everyStatusActionPairMatchesTheDocumentedTransitionTable() {
        for (WorkflowAction action : WorkflowAction.values()) {
            for (CampaignStatus status : CampaignStatus.values()) {
                boolean expected = EXPECTED.get(action).contains(status);
                assertThat(machine.canApply(status, action))
                        .as("%s from %s", action, status)
                        .isEqualTo(expected);
            }
        }
    }

    @Test
    void terminalStatusesAcceptNoActions() {
        for (CampaignStatus terminal : EnumSet.of(CampaignStatus.COMPLETED, CampaignStatus.CANCELLED)) {
            for (WorkflowAction action : WorkflowAction.values()) {
                assertThat(machine.canApply(terminal, action)).as("%s from %s", action, terminal).isFalse();
            }
        }
    }

    @Test
    void illegalTransitionExplainsWhatIsAllowed() {
        assertThatThrownBy(() -> machine.assertCanApply(CampaignStatus.DRAFT, WorkflowAction.START))
                .isInstanceOf(InvalidTransitionException.class)
                .hasMessageContaining("Cannot START a campaign in status DRAFT")
                .hasMessageContaining("APPROVED");
    }
}
