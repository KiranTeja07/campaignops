package com.campaignops.eval;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import com.campaignops.seed.DemoDataSeeder;

/**
 * Boots the full application on a random port (H2, in-process messaging, scheduled outbox relay)
 * and runs the evaluation datasets over real HTTP. Run with {@code mvn verify -Peval}.
 */
@Tag("evaluation")
@DisabledIfSystemProperty(named = "eval.baseUrl", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.outbox.relay-enabled=true",
        "app.outbox.relay-interval-ms=100",
        "spring.datasource.url=jdbc:h2:mem:eval;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "logging.level.root=WARN"
})
@ActiveProfiles("test")
class EvaluationSuiteTest {

    @LocalServerPort
    int port;

    @Test
    void evaluationMeetsQualityGates() throws Exception {
        String baseUrl = "http://localhost:" + port;
        Path evalDir = Path.of(System.getProperty("eval.dir", "../eval"));
        Map<String, Object> report = new EvaluationRunner(baseUrl, evalDir, DemoDataSeeder.DEMO_PASSWORD)
                .run("embedded (H2, in-process messaging)");
        assertThat(report.get("passed"))
                .as("quality gates; see eval/reports/latest.md\n%s", report.get("gates"))
                .isEqualTo(true);
    }
}
