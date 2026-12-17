package com.campaignops.eval;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

/**
 * Replays the labelled datasets in {@code eval/datasets} against a running CampaignOps API and
 * scores routing accuracy, workflow conformance, audit completeness, notification precision/recall
 * and latency. Writes {@code eval/reports/latest.json} and {@code latest.md}.
 *
 * <p>Run standalone against any deployment:
 * {@code java ... EvaluationRunner http://localhost:8080 ../eval}
 */
public final class EvaluationRunner {

    private static final List<String> USERS = List.of("admin", "alice", "ravi", "bob", "maria", "carol", "dave", "erin");
    private static final long NOTIFICATION_TIMEOUT_MS = 8_000;

    private final EvalHttpClient api;
    private final Path evalDir;
    private final ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    public EvaluationRunner(String baseUrl, Path evalDir, String password) {
        this.api = new EvalHttpClient(baseUrl, password);
        this.evalDir = evalDir;
    }

    public static void main(String[] args) throws Exception {
        String baseUrl = args.length > 0 ? args[0] : "http://localhost:8080";
        Path dir = Path.of(args.length > 1 ? args[1] : "../eval");
        Map<String, Object> report = new EvaluationRunner(baseUrl, dir, "password123").run(baseUrl);
        System.exit(Boolean.TRUE.equals(report.get("passed")) ? 0 : 1);
    }

    public Map<String, Object> run(String target) throws IOException {
        JsonNode routing = json.readTree(evalDir.resolve("datasets/routing-cases.json").toFile());
        JsonNode scenarios = json.readTree(evalDir.resolve("datasets/workflow-scenarios.json").toFile());
        JsonNode thresholds = json.readTree(evalDir.resolve("thresholds.json").toFile());

        warmUp();
        api.resetLatencies();

        Map<String, Object> routingResult = evaluateRouting(routing.get("cases"));
        Map<String, Object> workflowResult = evaluateWorkflows(scenarios.get("scenarios"));
        benchmarkReads();

        Map<String, Map<String, Object>> latency = summariseLatency(api.latencies());
        @SuppressWarnings("unchecked")
        List<Double> deliveries = (List<Double>) workflowResult.remove("_deliveryMs");
        Map<String, Object> delivery = stats(deliveries);

        Map<String, Double> metrics = new LinkedHashMap<>();
        metrics.put("routingAccuracy", (Double) routingResult.get("accuracy"));
        metrics.put("workflowStepConformance", (Double) workflowResult.get("stepConformance"));
        metrics.put("workflowScenarioPassRate", (Double) workflowResult.get("scenarioPassRate"));
        metrics.put("auditCompleteness", (Double) workflowResult.get("auditCompleteness"));
        metrics.put("auditChainIntegrity", (Double) workflowResult.get("auditChainIntegrity"));
        metrics.put("notificationPrecision", (Double) workflowResult.get("notificationPrecision"));
        metrics.put("notificationRecall", (Double) workflowResult.get("notificationRecall"));
        metrics.put("listLatencyP95Ms", p95(latency, "GET /api/campaigns"));
        metrics.put("transitionLatencyP95Ms", p95(latency, "POST /api/campaigns/{id}/transitions"));
        metrics.put("notificationDeliveryP95Ms", ((Number) delivery.getOrDefault("p95", 0.0)).doubleValue());

        List<Map<String, Object>> gates = new ArrayList<>();
        boolean passed = true;
        for (Map.Entry<String, JsonNode> t : (Iterable<Map.Entry<String, JsonNode>>) thresholds::fields) {
            double threshold = t.getValue().asDouble();
            double actual = metrics.getOrDefault(t.getKey(), Double.NaN);
            boolean lowerIsBetter = t.getKey().endsWith("Ms");
            boolean ok = lowerIsBetter ? actual <= threshold : actual >= threshold;
            passed &= ok;
            gates.add(ordered("metric", t.getKey(), "threshold", (lowerIsBetter ? "<= " : ">= ") + threshold,
                    "actual", round(actual), "passed", ok));
        }

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("generatedAt", Instant.now().toString());
        report.put("target", target);
        report.put("passed", passed);
        report.put("metrics", roundAll(metrics));
        report.put("gates", gates);
        report.put("latencyMs", latency);
        report.put("notificationDeliveryMs", delivery);
        report.put("routing", routingResult);
        report.put("workflows", workflowResult);
        write(report);
        return report;
    }

    // ---- Routing -------------------------------------------------------------------------------------------

    private Map<String, Object> evaluateRouting(JsonNode cases) {
        int correct = 0;
        Map<String, int[]> perGroup = new TreeMap<>(); // tp, fp, fn
        List<Map<String, Object>> failures = new ArrayList<>();
        for (JsonNode c : cases) {
            EvalHttpClient.Response r = api.post("alice", "POST /api/approval-rules/preview",
                    "/api/approval-rules/preview", json.convertValue(c.get("input"), Map.class));
            List<String> actual = new ArrayList<>();
            r.body().path("steps").forEach(s -> actual.add(s.get("stepOrder").asInt() + ":" + s.get("approverGroup").asText()));
            List<String> expected = new ArrayList<>();
            c.get("expected").forEach(e -> expected.add(e.asText()));

            if (actual.equals(expected)) {
                correct++;
            } else {
                failures.add(ordered("id", c.get("id").asText(), "expected", expected, "actual", actual));
            }
            List<String> expGroups = expected.stream().map(s -> s.substring(2)).toList();
            List<String> actGroups = actual.stream().map(s -> s.substring(2)).toList();
            for (String g : actGroups) {
                perGroup.computeIfAbsent(g, k -> new int[3])[expGroups.contains(g) ? 0 : 1]++;
            }
            for (String g : expGroups) {
                if (!actGroups.contains(g)) {
                    perGroup.computeIfAbsent(g, k -> new int[3])[2]++;
                }
            }
        }
        Map<String, Object> groups = new TreeMap<>();
        perGroup.forEach((g, m) -> groups.put(g, ordered(
                "precision", round(ratio(m[0], m[0] + m[1])), "recall", round(ratio(m[0], m[0] + m[2])))));
        return ordered("cases", cases.size(), "correct", correct, "accuracy", ratio(correct, cases.size()),
                "perGroup", groups, "failures", failures);
    }

    // ---- Workflows -----------------------------------------------------------------------------------------

    private Map<String, Object> evaluateWorkflows(JsonNode scenarios) {
        int steps = 0;
        int stepsOk = 0;
        int scenariosOk = 0;
        int auditOk = 0;
        int chainOk = 0;
        int tp = 0;
        int expectedTotal = 0;
        int actualTotal = 0;
        List<Double> deliveryMs = new ArrayList<>();
        List<Map<String, Object>> results = new ArrayList<>();

        for (JsonNode s : scenarios) {
            long id = createCampaign(s.get("campaign"));
            List<Map<String, Object>> stepFailures = new ArrayList<>();
            long lastTransitionAt = System.nanoTime();
            for (JsonNode step : s.get("steps")) {
                steps++;
                Map<String, Object> body = new HashMap<>();
                body.put("action", step.get("action").asText());
                if (step.has("comment")) {
                    body.put("comment", step.get("comment").asText());
                }
                if (step.has("progress")) {
                    body.put("progress", step.get("progress").asInt());
                }
                EvalHttpClient.Response r = api.post(step.get("actor").asText(), "POST /api/campaigns/{id}/transitions",
                        "/api/campaigns/" + id + "/transitions", body);
                lastTransitionAt = System.nanoTime();
                String status = api.get("alice", "GET /api/campaigns/{id}", "/api/campaigns/" + id)
                        .body().path("status").asText();
                boolean ok = r.status() == step.get("expectHttp").asInt()
                        && status.equals(step.get("expectStatus").asText());
                if (ok) {
                    stepsOk++;
                } else {
                    stepFailures.add(ordered("actor", step.get("actor").asText(), "action", step.get("action").asText(),
                            "expectedHttp", step.get("expectHttp").asInt(), "actualHttp", r.status(),
                            "expectedStatus", step.get("expectStatus").asText(), "actualStatus", status,
                            "detail", r.body().path("detail").asText(null)));
                }
            }

            JsonNode audit = api.get("alice", "GET /api/campaigns/{id}/audit", "/api/campaigns/" + id + "/audit").body();
            List<String> auditActions = new ArrayList<>();
            audit.forEach(a -> auditActions.add(a.get("action").asText()));
            List<String> expectedAudit = new ArrayList<>();
            s.get("expectedAudit").forEach(a -> expectedAudit.add(a.asText()));
            boolean auditMatch = auditActions.equals(expectedAudit);
            boolean chainIntact = auditChainIntact(audit);

            List<String> expectedNotes = new ArrayList<>();
            s.get("expectedNotifications").forEach(n -> expectedNotes.add(n.asText()));
            Collections.sort(expectedNotes);
            List<String> actualNotes = awaitNotifications(id, expectedNotes, lastTransitionAt, deliveryMs);
            int matched = multisetIntersection(expectedNotes, actualNotes);
            tp += matched;
            expectedTotal += expectedNotes.size();
            actualTotal += actualNotes.size();

            boolean notesMatch = expectedNotes.equals(actualNotes);
            boolean scenarioOk = stepFailures.isEmpty() && auditMatch && chainIntact && notesMatch;
            scenariosOk += scenarioOk ? 1 : 0;
            auditOk += auditMatch ? 1 : 0;
            chainOk += chainIntact ? 1 : 0;

            Map<String, Object> result = ordered("id", s.get("id").asText(), "name", s.get("name").asText(),
                    "campaignId", id, "passed", scenarioOk, "steps", s.get("steps").size(),
                    "stepFailures", stepFailures, "auditMatch", auditMatch, "auditChainIntact", chainIntact);
            if (!auditMatch) {
                result.put("expectedAudit", expectedAudit);
                result.put("actualAudit", auditActions);
            }
            if (!notesMatch) {
                result.put("expectedNotifications", expectedNotes);
                result.put("actualNotifications", actualNotes);
            }
            results.add(result);
        }

        Map<String, Object> out = ordered("scenarios", scenarios.size(), "steps", steps,
                "stepConformance", ratio(stepsOk, steps),
                "scenarioPassRate", ratio(scenariosOk, scenarios.size()),
                "auditCompleteness", ratio(auditOk, scenarios.size()),
                "auditChainIntegrity", ratio(chainOk, scenarios.size()),
                "notificationPrecision", actualTotal == 0 ? 1.0 : ratio(tp, actualTotal),
                "notificationRecall", expectedTotal == 0 ? 1.0 : ratio(tp, expectedTotal),
                "results", results);
        out.put("_deliveryMs", deliveryMs);
        return out;
    }

    /** Each status-changing audit entry must start where the previous one ended. */
    private static boolean auditChainIntact(JsonNode audit) {
        String current = null;
        for (JsonNode a : audit) {
            String from = a.path("fromStatus").asText(null);
            String to = a.path("toStatus").asText(null);
            if (current != null && from != null && !from.equals(current)) {
                return false;
            }
            if (to != null) {
                current = to;
            }
        }
        return true;
    }

    private List<String> awaitNotifications(long campaignId, List<String> expected, long since, List<Double> deliveryMs) {
        long deadline = System.currentTimeMillis() + (expected.isEmpty() ? 1_500 : NOTIFICATION_TIMEOUT_MS);
        List<String> actual = fetchNotifications(campaignId);
        while (!actual.equals(expected) && System.currentTimeMillis() < deadline) {
            sleep(100);
            actual = fetchNotifications(campaignId);
        }
        if (!expected.isEmpty() && actual.equals(expected)) {
            deliveryMs.add((System.nanoTime() - since) / 1_000_000.0);
        }
        return actual;
    }

    private List<String> fetchNotifications(long campaignId) {
        List<String> found = new ArrayList<>();
        for (String user : USERS) {
            api.get(user, null, "/api/notifications?limit=100").body().forEach(n -> {
                if (n.path("campaignId").asLong() == campaignId) {
                    found.add(user + ":" + n.get("type").asText());
                }
            });
        }
        Collections.sort(found);
        return found;
    }

    private long createCampaign(JsonNode spec) {
        String type = spec.get("typeCode").asText();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "EVAL " + type + " " + spec.get("budget").asText());
        body.put("description", "Created by the evaluation harness");
        body.put("typeCode", type);
        body.put("budget", spec.get("budget").decimalValue());
        body.put("region", spec.get("region").asText());
        body.put("priority", spec.get("priority").asText());
        body.put("startDate", LocalDate.now().plusDays(14).toString());
        body.put("endDate", LocalDate.now().plusDays(30).toString());
        body.put("formData", "incomplete".equals(spec.path("form").asText()) ? Map.of("discountType", "Percentage") : validForm(type));
        EvalHttpClient.Response r = api.post(spec.get("owner").asText(), "POST /api/campaigns", "/api/campaigns", body);
        if (r.status() != 201) {
            throw new IllegalStateException("Could not create eval campaign: HTTP " + r.status() + " " + r.body());
        }
        return r.body().get("id").asLong();
    }

    private static Map<String, Object> validForm(String type) {
        return switch (type) {
            case "EMAIL" -> Map.of("audienceSegment", "All customers", "subjectLine", "Evaluation send",
                    "sendVolume", 5000, "senderEmail", "eval@example.com");
            case "SOCIAL_MEDIA" -> Map.of("platforms", List.of("LinkedIn"), "postCount", 3);
            case "EVENT" -> Map.of("venue", "Eval Hall", "format", "Virtual", "expectedAttendees", 100,
                    "eventDate", LocalDate.now().plusDays(20).toString());
            case "PROMOTION" -> Map.of("discountType", "Percentage", "discountValue", 10, "couponCode", "EVAL10",
                    "terms", "Evaluation only");
            default -> throw new IllegalArgumentException("Unknown type " + type);
        };
    }

    // ---- Latency -------------------------------------------------------------------------------------------

    private void warmUp() {
        for (int i = 0; i < 20; i++) {
            api.get("alice", "warmup", "/api/campaigns?size=20");
        }
    }

    private void benchmarkReads() {
        long sampleId = api.get("alice", null, "/api/campaigns?size=1").body().path("content").path(0).path("id").asLong();
        for (int i = 0; i < 100; i++) {
            api.get("alice", "GET /api/campaigns", "/api/campaigns?size=20&page=" + (i % 3));
        }
        for (int i = 0; i < 50; i++) {
            api.get("bob", "GET /api/campaigns/{id}", "/api/campaigns/" + sampleId);
            api.get("carol", "GET /api/approvals/inbox", "/api/approvals/inbox");
        }
    }

    private static Map<String, Map<String, Object>> summariseLatency(Map<String, List<Double>> raw) {
        Map<String, Map<String, Object>> out = new TreeMap<>();
        raw.forEach((label, samples) -> out.put(label, stats(samples)));
        return out;
    }

    private static Map<String, Object> stats(List<Double> samples) {
        if (samples == null || samples.isEmpty()) {
            return ordered("count", 0);
        }
        List<Double> sorted = new ArrayList<>(samples);
        Collections.sort(sorted);
        return ordered("count", sorted.size(), "p50", round(percentile(sorted, 50)), "p95", round(percentile(sorted, 95)),
                "p99", round(percentile(sorted, 99)), "max", round(sorted.get(sorted.size() - 1)));
    }

    /** Nearest-rank percentile. */
    private static double percentile(List<Double> sorted, double p) {
        int rank = (int) Math.ceil(p / 100.0 * sorted.size());
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, rank - 1)));
    }

    private static double p95(Map<String, Map<String, Object>> latency, String label) {
        Map<String, Object> s = latency.get(label);
        return s == null || !s.containsKey("p95") ? Double.NaN : ((Number) s.get("p95")).doubleValue();
    }

    // ---- Report --------------------------------------------------------------------------------------------

    private void write(Map<String, Object> report) throws IOException {
        Path dir = evalDir.resolve("reports");
        Files.createDirectories(dir);
        json.writeValue(dir.resolve("latest.json").toFile(), report);
        Files.writeString(dir.resolve("latest.md"), markdown(report));
    }

    @SuppressWarnings("unchecked")
    private static String markdown(Map<String, Object> r) {
        StringBuilder md = new StringBuilder();
        md.append("# CampaignOps evaluation report\n\n");
        md.append("- Generated: ").append(r.get("generatedAt")).append('\n');
        md.append("- Target: ").append(r.get("target")).append('\n');
        md.append("- Result: **").append(Boolean.TRUE.equals(r.get("passed")) ? "PASSED" : "FAILED").append("**\n\n");

        md.append("## Quality gates\n\n| Metric | Threshold | Actual | Result |\n|---|---|---|---|\n");
        for (Map<String, Object> g : (List<Map<String, Object>>) r.get("gates")) {
            md.append("| ").append(g.get("metric")).append(" | ").append(g.get("threshold")).append(" | ")
                    .append(g.get("actual")).append(" | ").append(Boolean.TRUE.equals(g.get("passed")) ? "pass" : "FAIL")
                    .append(" |\n");
        }

        md.append("\n## All metrics\n\n| Metric | Value |\n|---|---|\n");
        ((Map<String, Object>) r.get("metrics")).forEach((k, v) -> md.append("| ").append(k).append(" | ").append(v).append(" |\n"));

        md.append("\n## Latency (ms)\n\n| Route | Count | p50 | p95 | p99 | Max |\n|---|---|---|---|---|---|\n");
        ((Map<String, Map<String, Object>>) r.get("latencyMs")).forEach((route, s) -> md.append("| ").append(route)
                .append(" | ").append(s.get("count")).append(" | ").append(s.get("p50")).append(" | ").append(s.get("p95"))
                .append(" | ").append(s.get("p99")).append(" | ").append(s.get("max")).append(" |\n"));
        Map<String, Object> d = (Map<String, Object>) r.get("notificationDeliveryMs");
        md.append("\nNotification delivery (last transition until every expected notification is visible): p50 ")
                .append(d.get("p50")).append(" ms, p95 ").append(d.get("p95")).append(" ms over ").append(d.get("count"))
                .append(" scenarios.\n");

        Map<String, Object> routing = (Map<String, Object>) r.get("routing");
        md.append("\n## Routing\n\n").append(routing.get("correct")).append(" of ").append(routing.get("cases"))
                .append(" cases routed exactly as labelled.\n");
        for (Map<String, Object> f : (List<Map<String, Object>>) routing.get("failures")) {
            md.append("- ").append(f.get("id")).append(": expected ").append(f.get("expected"))
                    .append(", got ").append(f.get("actual")).append('\n');
        }

        md.append("\n## Workflow scenarios\n\n| ID | Scenario | Steps | Audit | Notifications | Result |\n|---|---|---|---|---|---|\n");
        Map<String, Object> workflows = (Map<String, Object>) r.get("workflows");
        for (Map<String, Object> s : (List<Map<String, Object>>) workflows.get("results")) {
            boolean notesOk = !s.containsKey("actualNotifications");
            md.append("| ").append(s.get("id")).append(" | ").append(s.get("name")).append(" | ")
                    .append(((List<?>) s.get("stepFailures")).isEmpty() ? "ok" : "mismatch").append(" | ")
                    .append(Boolean.TRUE.equals(s.get("auditMatch")) ? "ok" : "mismatch").append(" | ")
                    .append(notesOk ? "ok" : "mismatch").append(" | ")
                    .append(Boolean.TRUE.equals(s.get("passed")) ? "pass" : "FAIL").append(" |\n");
        }
        return md.toString();
    }

    // ---- Helpers -------------------------------------------------------------------------------------------

    private static int multisetIntersection(List<String> a, List<String> b) {
        Map<String, Integer> counts = new HashMap<>();
        a.forEach(x -> counts.merge(x, 1, Integer::sum));
        int matched = 0;
        for (String x : b) {
            Integer c = counts.get(x);
            if (c != null && c > 0) {
                counts.put(x, c - 1);
                matched++;
            }
        }
        return matched;
    }

    private static double ratio(int num, int den) {
        return den == 0 ? 1.0 : (double) num / den;
    }

    private static double round(double v) {
        return Double.isNaN(v) ? v : Math.round(v * 1000.0) / 1000.0;
    }

    private static Map<String, Object> roundAll(Map<String, Double> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(k, round(v)));
        return out;
    }

    private static Map<String, Object> ordered(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
