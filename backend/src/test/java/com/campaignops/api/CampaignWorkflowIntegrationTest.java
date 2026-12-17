package com.campaignops.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.campaignops.events.OutboxRelay;
import com.campaignops.notification.Notification;
import com.campaignops.notification.NotificationRepository;
import com.campaignops.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;

class CampaignWorkflowIntegrationTest extends IntegrationTestSupport {

    @Autowired
    OutboxRelay relay;

    @Autowired
    NotificationRepository notifications;

    @Test
    void multiStepApprovalFromDraftToCompleted() throws Exception {
        long id = createCampaign("alice", "PROMOTION", 120_000, "EU", "HIGH");

        transition("alice", id, "SUBMIT", "Please review")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.approvals", hasSize(3)))
                .andExpect(jsonPath("$.approvals[0].approverGroup").value("MARKETING"))
                .andExpect(jsonPath("$.approvals[0].active").value(true))
                .andExpect(jsonPath("$.approvals[1].active").value(false));

        // Step 2 approvers must wait for step 1.
        transition("carol", id, "APPROVE", null).andExpect(status().isForbidden());

        transition("bob", id, "APPROVE", "Marketing OK")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        // FINANCE and LEGAL run in parallel at step 2.
        getAs("carol", "/api/approvals/inbox").andExpect(jsonPath("$[?(@.campaignId == " + id + ")]", hasSize(1)));
        getAs("dave", "/api/approvals/inbox").andExpect(jsonPath("$[?(@.campaignId == " + id + ")]", hasSize(1)));

        transition("carol", id, "APPROVE", null).andExpect(jsonPath("$.status").value("SUBMITTED"));
        transition("dave", id, "APPROVE", "Terms fine")
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.availableActions").isEmpty());

        getAs("alice", "/api/campaigns/{id}", id)
                .andExpect(jsonPath("$.availableActions", containsInAnyOrder("START", "CANCEL")));

        transition("alice", id, "START", null).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        postAs("alice", "/api/campaigns/{id}/transitions", Map.of("action", "UPDATE_PROGRESS", "progress", 70), id)
                .andExpect(jsonPath("$.progress").value(70));
        transition("alice", id, "COMPLETE", "Done")
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.progress").value(100));

        JsonNode audit = body(getAs("alice", "/api/campaigns/{id}/audit", id));
        assertThat(actions(audit)).containsExactly("CREATED", "SUBMITTED", "APPROVAL_GRANTED", "APPROVAL_GRANTED",
                "APPROVAL_GRANTED", "APPROVED", "STARTED", "PROGRESS_UPDATED", "COMPLETED");
        assertThat(audit.get(1).get("details").get("route").toString()).contains("1:MARKETING", "2:FINANCE", "2:LEGAL");

        relay.publishPending();
        List<Notification> sent = notifications.findByCampaignIdOrderByIdAsc(id);
        assertThat(sent).extracting(Notification::getRecipient)
                .contains("bob", "maria", "carol", "dave", "alice")
                .doesNotContain("erin");
        assertThat(sent).filteredOn(n -> n.getRecipient().equals("alice"))
                .extracting(Notification::getType)
                .contains("APPROVAL_PROGRESS", "CAMPAIGN_APPROVED");
    }

    @Test
    void rejectionRequiresACommentAndReopenStartsANewRound() throws Exception {
        long id = createCampaign("ravi", "EMAIL", 5_000, "NA", "LOW");
        transition("ravi", id, "SUBMIT", null).andExpect(status().isOk());

        transition("maria", id, "REJECT", " ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("comment"));

        transition("maria", id, "REJECT", "Subject line is off-brand")
                .andExpect(jsonPath("$.status").value("REJECTED"));
        transition("ravi", id, "REOPEN", null).andExpect(jsonPath("$.status").value("DRAFT"));
        transition("ravi", id, "SUBMIT", "Fixed subject")
                .andExpect(jsonPath("$.submissionRound").value(2))
                .andExpect(jsonPath("$.approvals", hasSize(2)))
                .andExpect(jsonPath("$.approvals[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.approvals[1].status").value("PENDING"));
    }

    @Test
    void approversCannotApproveTheirOwnCampaign() throws Exception {
        long id = createCampaign("bob", "SOCIAL_MEDIA", 1_000, "NA", "LOW");
        transition("bob", id, "SUBMIT", null).andExpect(status().isOk());

        transition("bob", id, "APPROVE", null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("You cannot approve or reject your own campaign"));
        getAs("bob", "/api/approvals/inbox").andExpect(jsonPath("$[?(@.campaignId == " + id + ")]").isEmpty());

        transition("maria", id, "APPROVE", null).andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void illegalTransitionsAreRejectedWith409AndLeaveNoAuditTrace() throws Exception {
        long id = createCampaign("alice", "EMAIL", 1_000, "NA", "LOW");

        transition("alice", id, "START", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Invalid workflow transition"));
        transition("alice", id, "COMPLETE", null).andExpect(status().isConflict());
        transition("alice", id, "APPROVE", null).andExpect(status().isConflict());

        assertThat(actions(body(getAs("alice", "/api/campaigns/{id}/audit", id)))).containsExactly("CREATED");
    }

    @Test
    void incompleteFormsCannotBeSubmitted() throws Exception {
        Map<String, Object> partialForm = Map.of("discountType", "Percentage");
        long id = body(postAs("alice", "/api/campaigns",
                campaignRequest("Partial promo", "PROMOTION", 1_000, "NA", "LOW", partialForm)))
                .get("id").asLong();

        transition("alice", id, "SUBMIT", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Campaign is not ready for submission"))
                .andExpect(jsonPath("$.errors[*].field",
                        containsInAnyOrder("formData.discountValue", "formData.couponCode", "formData.terms")));
        getAs("alice", "/api/campaigns/{id}", id).andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void cancellingASubmittedCampaignSkipsOpenApprovalsAndTellsTheApprovers() throws Exception {
        long id = createCampaign("alice", "EVENT", 10_000, "EU", "MEDIUM");
        transition("alice", id, "SUBMIT", null);
        transition("bob", id, "APPROVE", null);

        transition("admin", id, "CANCEL", "Budget freeze")
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.approvals[1].approverGroup").value("LEGAL"))
                .andExpect(jsonPath("$.approvals[1].status").value("SKIPPED"));

        relay.publishPending();
        assertThat(notifications.findByCampaignIdOrderByIdAsc(id))
                .filteredOn(n -> n.getType().equals("CAMPAIGN_CANCELLED"))
                .extracting(Notification::getRecipient)
                .containsExactlyInAnyOrder("alice", "dave", "bob", "maria");
    }

    @Test
    void notificationsAreNotDuplicatedWhenTheRelayRunsAgain() throws Exception {
        long id = createCampaign("ravi", "EMAIL", 2_000, "NA", "LOW");
        transition("ravi", id, "SUBMIT", null);
        relay.publishPending();
        int first = notifications.findByCampaignIdOrderByIdAsc(id).size();
        relay.publishPending();
        assertThat(notifications.findByCampaignIdOrderByIdAsc(id)).hasSize(first);
        assertThat(first).isEqualTo(2);
    }

    private static List<String> actions(JsonNode audit) {
        List<String> out = new ArrayList<>();
        audit.forEach(e -> out.add(e.get("action").asText()));
        return out;
    }
}
