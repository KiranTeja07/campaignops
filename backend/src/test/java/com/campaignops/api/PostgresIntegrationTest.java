package com.campaignops.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.campaignops.support.IntegrationTestSupport;

/**
 * Runs against real PostgreSQL to cover what H2 cannot: the jsonb columns and the trigger that
 * makes the audit table append-only. Skipped automatically when Docker is unavailable.
 */
@Testcontainers(disabledWithoutDocker = true)
class PostgresIntegrationTest extends IntegrationTestSupport {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void workflowRunsOnPostgresWithJsonbFormData() throws Exception {
        long id = createCampaign("alice", "PROMOTION", 75_000, "NA", "HIGH");
        transition("alice", id, "SUBMIT", null).andExpect(status().isOk());
        transition("bob", id, "APPROVE", null).andExpect(jsonPath("$.status").value("SUBMITTED"));

        getAs("alice", "/api/campaigns/{id}", id)
                .andExpect(jsonPath("$.formData.couponCode").value("TEST20"))
                .andExpect(jsonPath("$.approvals.length()").value(3));

        String type = jdbc.queryForObject(
                "select data_type from information_schema.columns where table_name = 'campaigns' and column_name = 'form_data'",
                String.class);
        assertThat(type).isEqualTo("jsonb");
        assertThat(jdbc.queryForObject("select form_data ->> 'couponCode' from campaigns where id = ?", String.class, id))
                .isEqualTo("TEST20");
    }

    @Test
    void auditTrailCannotBeModifiedOrDeleted() throws Exception {
        long id = createCampaign("alice", "EMAIL", 1_000, "NA", "LOW");

        assertThatThrownBy(() -> jdbc.update("update audit_events set actor = 'mallory' where campaign_id = ?", id))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from audit_events where campaign_id = ?", id))
                .hasMessageContaining("append-only");
    }
}
