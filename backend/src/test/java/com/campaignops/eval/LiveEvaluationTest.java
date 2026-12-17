package com.campaignops.eval;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Runs the evaluation against an already-deployed stack (docker compose, Kubernetes, AWS):
 * {@code mvn verify -Peval -Deval.baseUrl=http://localhost:8080}. The target must have demo data seeded.
 */
@Tag("evaluation")
@EnabledIfSystemProperty(named = "eval.baseUrl", matches = ".+")
class LiveEvaluationTest {

    @Test
    void deployedStackMeetsQualityGates() throws Exception {
        String baseUrl = System.getProperty("eval.baseUrl");
        Path evalDir = Path.of(System.getProperty("eval.dir", "../eval"));
        String password = System.getProperty("eval.password", "password123");
        Map<String, Object> report = new EvaluationRunner(baseUrl, evalDir, password).run(baseUrl);
        assertThat(report.get("passed")).as("quality gates\n%s", report.get("gates")).isEqualTo(true);
    }
}
