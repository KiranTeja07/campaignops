package com.campaignops.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.campaignops.seed.DemoDataSeeder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Boots the full app on H2 with demo users, campaign types and approval rules as fixtures. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTestSupport {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper json;

    private static final Map<String, String> tokens = new ConcurrentHashMap<>();

    protected String token(String username) {
        return tokens.computeIfAbsent(username, u -> {
            try {
                String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsString(Map.of("username", u, "password", DemoDataSeeder.DEMO_PASSWORD))))
                        .andReturn().getResponse().getContentAsString();
                return json.readTree(body).get("token").asText();
            } catch (Exception e) {
                throw new IllegalStateException("Login failed for " + u, e);
            }
        });
    }

    protected ResultActions getAs(String user, String url, Object... vars) throws Exception {
        return mvc.perform(auth(get(url, vars), user));
    }

    protected ResultActions postAs(String user, String url, Object body, Object... vars) throws Exception {
        return mvc.perform(auth(post(url, vars), user).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    protected ResultActions putAs(String user, String url, Object body, Object... vars) throws Exception {
        return mvc.perform(auth(put(url, vars), user).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    protected ResultActions transition(String user, long campaignId, String action, String comment) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("action", action);
        body.put("comment", comment);
        return postAs(user, "/api/campaigns/{id}/transitions", body, campaignId);
    }

    protected JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    protected long createCampaign(String owner, String type, long budget, String region, String priority) throws Exception {
        String body = postAs(owner, "/api/campaigns", campaignRequest("IT " + type + " " + budget, type, budget,
                region, priority, validForm(type))).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    protected Map<String, Object> campaignRequest(String title, String type, long budget, String region,
                                                  String priority, Map<String, Object> form) {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("title", title);
        req.put("description", "Created by an integration test");
        req.put("typeCode", type);
        req.put("budget", budget);
        req.put("region", region);
        req.put("priority", priority);
        req.put("startDate", LocalDate.now().plusDays(10).toString());
        req.put("endDate", LocalDate.now().plusDays(20).toString());
        req.put("formData", form);
        return req;
    }

    protected static Map<String, Object> validForm(String type) {
        return switch (type) {
            case "EMAIL" -> Map.of("audienceSegment", "All customers", "subjectLine", "Hello",
                    "sendVolume", 5000, "senderEmail", "news@example.com");
            case "SOCIAL_MEDIA" -> Map.of("platforms", List.of("Instagram"), "postCount", 5);
            case "EVENT" -> Map.of("venue", "Hall A", "format", "Hybrid", "expectedAttendees", 200,
                    "eventDate", LocalDate.now().plusDays(12).toString());
            case "PROMOTION" -> Map.of("discountType", "Percentage", "discountValue", 20,
                    "couponCode", "TEST20", "terms", "One per customer");
            default -> throw new IllegalArgumentException(type);
        };
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder builder, String user) {
        return user == null ? builder : builder.header("Authorization", "Bearer " + token(user));
    }
}
