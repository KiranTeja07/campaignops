package com.campaignops.api;

import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.campaignops.support.IntegrationTestSupport;

class SecurityIntegrationTest extends IntegrationTestSupport {

    @Test
    void loginReturnsTokenAndProfile() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"carol\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.displayName").value("Carol Chen"))
                .andExpect(jsonPath("$.user.approverGroups[0]").value("FINANCE"));
    }

    @Test
    void wrongPasswordIsRejectedWithoutRevealingWhichPartWasWrong() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"carol\",\"password\":\"nope\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid username or password"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ghost\",\"password\":\"nope\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void apiRequiresABearerToken() throws Exception {
        mvc.perform(get("/api/campaigns")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/campaigns").header("Authorization", "Bearer not-a-jwt")).andExpect(status().isUnauthorized());
    }

    @Test
    void healthAndApiDocsArePublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void meReflectsTheTokenOwner() throws Exception {
        getAs("admin", "/api/auth/me")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.roles", hasItems("ADMIN", "REQUESTER")));
    }

    @Test
    void adminEndpointsAreForbiddenToOtherRoles() throws Exception {
        getAs("alice", "/api/users").andExpect(status().isForbidden());
        getAs("admin", "/api/users").andExpect(status().isOk());
        postAs("bob", "/api/approval-rules", Map.of("name", "x", "stepOrder", 1, "approverGroup", "OPS"))
                .andExpect(status().isForbidden());
    }

    @Test
    void approverOnlyUsersCannotCreateCampaigns() throws Exception {
        postAs("carol", "/api/campaigns", campaignRequest("Nope", "EMAIL", 10, "NA", "LOW", validForm("EMAIL")))
                .andExpect(status().isForbidden());
    }
}
