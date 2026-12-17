package com.campaignops.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.oneOf;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.campaignops.events.OutboxRelay;
import com.campaignops.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;

class CampaignApiIntegrationTest extends IntegrationTestSupport {

    @Autowired
    OutboxRelay relay;

    @Test
    void createReturnsDraftWithReferenceAndEditableFlag() throws Exception {
        postAs("alice", "/api/campaigns", campaignRequest("Launch", "EMAIL", 9_000, "NA", "LOW", validForm("EMAIL")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference", startsWith("CMP-")))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.typeName").value("Email campaign"))
                .andExpect(jsonPath("$.editable").value(true))
                .andExpect(jsonPath("$.availableActions", containsInAnyOrder("SUBMIT", "CANCEL")));
    }

    @Test
    void invalidRequestsReturnFieldLevelErrors() throws Exception {
        Map<String, Object> req = campaignRequest("", "EMAIL", -5, "NA", "LOW", Map.of());
        postAs("alice", "/api/campaigns", req)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("title", "budget")));

        Map<String, Object> badDates = campaignRequest("Dates", "EMAIL", 5, "NA", "LOW",
                Map.of("sendVolume", 10, "unknown", "x"));
        badDates.put("endDate", "2020-01-01");
        postAs("alice", "/api/campaigns", badDates)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field",
                        containsInAnyOrder("endDate", "formData.sendVolume", "formData.unknown")));

        postAs("alice", "/api/campaigns", campaignRequest("Type", "NOPE", 5, "NA", "LOW", Map.of()))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyTheOwnerCanEditAndOnlyWhileDraft() throws Exception {
        long id = createCampaign("alice", "EMAIL", 1_000, "NA", "LOW");
        JsonNode current = body(getAs("alice", "/api/campaigns/{id}", id));

        Map<String, Object> edit = campaignRequest("Renamed", "EMAIL", 2_000, "NA", "MEDIUM", validForm("EMAIL"));
        edit.put("version", current.get("version").asLong());
        putAs("ravi", "/api/campaigns/{id}", edit, id).andExpect(status().isForbidden());
        putAs("alice", "/api/campaigns/{id}", edit, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Renamed"));

        // The same (now stale) version must be refused.
        putAs("alice", "/api/campaigns/{id}", edit, id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Concurrent modification"));

        JsonNode audit = body(getAs("alice", "/api/campaigns/{id}/audit", id));
        JsonNode updated = audit.get(1);
        assertThat(updated.get("action").asText()).isEqualTo("UPDATED");
        assertThat(updated.get("details").get("changedFields").toString())
                .contains("title", "budget", "priority");

        transition("alice", id, "SUBMIT", null);
        edit.remove("version");
        putAs("alice", "/api/campaigns/{id}", edit, id).andExpect(status().isConflict());
    }

    @Test
    void searchFiltersByStatusTypeOwnerAndText() throws Exception {
        long id = createCampaign("ravi", "SOCIAL_MEDIA", 777, "LATAM", "LOW");
        String reference = body(getAs("ravi", "/api/campaigns/{id}", id)).get("reference").asText();

        getAs("alice", "/api/campaigns?q={q}", reference.toLowerCase())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].ownerName").value("Ravi Kumar"));

        getAs("alice", "/api/campaigns?status=SUBMITTED&status=APPROVED&size=50")
                .andExpect(jsonPath("$.content[*].status", everyItem(oneOf("SUBMITTED", "APPROVED"))));

        getAs("alice", "/api/campaigns?type=SOCIAL_MEDIA&owner=ravi&region=LATAM")
                .andExpect(jsonPath("$.content[*].id", hasItem(is((int) id))))
                .andExpect(jsonPath("$.content[*].typeCode", everyItem(is("SOCIAL_MEDIA"))));

        getAs("alice", "/api/campaigns?page=0&size=2&sort=budget&dir=asc")
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(9)));
    }

    @Test
    void seededCampaignsShowPendingApprovalGroupsInTheList() throws Exception {
        getAs("alice", "/api/campaigns?q={q}", "Black Friday")
                .andExpect(jsonPath("$.content[0].status").value("SUBMITTED"))
                .andExpect(jsonPath("$.content[0].pendingApprovalGroups", containsInAnyOrder("FINANCE", "LEGAL")));
    }

    @Test
    void dashboardCountsByStatusAndPersonalQueues() throws Exception {
        getAs("erin", "/api/dashboard/summary")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.byStatus.COMPLETED", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.awaitingMyApproval", greaterThanOrEqualTo(1)));
    }

    @Test
    void routingPreviewAndRuleAdministration() throws Exception {
        postAs("alice", "/api/approval-rules/preview",
                Map.of("typeCode", "EVENT", "budget", 300000, "region", "NA", "priority", "MEDIUM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[*].approverGroup", contains("MARKETING", "FINANCE", "EXECUTIVE")));

        Map<String, Object> rule = new HashMap<>(Map.of("name", "APAC compliance", "stepOrder", 2,
                "approverGroup", "COMPLIANCE", "regions", List.of("APAC")));
        long ruleId = body(postAs("admin", "/api/approval-rules", rule).andExpect(status().isCreated()))
                .get("id").asLong();

        postAs("alice", "/api/approval-rules/preview",
                Map.of("typeCode", "EMAIL", "budget", 10, "region", "APAC", "priority", "LOW"))
                .andExpect(jsonPath("$.steps[*].approverGroup", contains("MARKETING", "COMPLIANCE")));

        rule.put("minBudget", 100);
        rule.put("maxBudget", 50);
        putAs("admin", "/api/approval-rules/{id}", rule, ruleId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("maxBudget"));

        mvc.perform(delete("/api/approval-rules/{id}", ruleId).header("Authorization", "Bearer " + token("admin")))
                .andExpect(status().isNoContent());
    }

    @Test
    void formTemplatesAreValidatedWhenAuthored() throws Exception {
        getAs("alice", "/api/form-templates").andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(4))));

        Map<String, Object> bad = Map.of("code", "WEBINAR", "name", "Webinar", "fields", List.of(
                Map.of("key", "topic", "label", "Topic", "type", "SELECT", "required", true)));
        postAs("admin", "/api/form-templates", bad)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("fields[0].options"));

        Map<String, Object> good = Map.of("code", "WEBINAR", "name", "Webinar", "fields", List.of(
                Map.of("key", "topic", "label", "Topic", "type", "TEXT", "required", true)));
        postAs("admin", "/api/form-templates", good).andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(1));
        postAs("admin", "/api/form-templates", good).andExpect(status().isBadRequest());
    }

    @Test
    void notificationInboxIsPrivatePerUser() throws Exception {
        long id = createCampaign("alice", "EMAIL", 3_000, "NA", "LOW");
        transition("alice", id, "SUBMIT", null);
        transition("maria", id, "REJECT", "Needs a clearer offer");
        relay.publishPending();

        JsonNode list = body(getAs("alice", "/api/notifications?unreadOnly=true&limit=50"));
        JsonNode rejected = null;
        for (JsonNode n : list) {
            if (n.get("campaignId").asLong() == id && n.get("type").asText().equals("CAMPAIGN_REJECTED")) {
                rejected = n;
            }
        }
        assertThat(rejected).isNotNull();
        long notificationId = rejected.get("id").asLong();

        postAs("bob", "/api/notifications/{id}/read", Map.of(), notificationId).andExpect(status().isForbidden());
        postAs("alice", "/api/notifications/{id}/read", Map.of(), notificationId).andExpect(status().isNoContent());
        postAs("alice", "/api/notifications/read-all", Map.of()).andExpect(status().isOk());
        getAs("alice", "/api/notifications/unread-count").andExpect(jsonPath("$.count").value(0));
    }
}
