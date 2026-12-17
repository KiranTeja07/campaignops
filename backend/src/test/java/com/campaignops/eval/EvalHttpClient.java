package com.campaignops.eval;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Minimal JSON-over-HTTP client that times every call under a route label. */
final class EvalHttpClient {

    record Response(int status, JsonNode body) {
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final String baseUrl;
    private final String password;
    private final Map<String, String> tokens = new HashMap<>();
    private final Map<String, List<Double>> latencies = new TreeMap<>();

    EvalHttpClient(String baseUrl, String password) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.password = password;
    }

    Response get(String user, String label, String path) {
        return send(user, label, HttpRequest.newBuilder(uri(path)).GET());
    }

    Response post(String user, String label, String path, Object body) {
        return send(user, label, HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(write(body))));
    }

    Map<String, List<Double>> latencies() {
        return latencies;
    }

    void resetLatencies() {
        latencies.clear();
    }

    private Response send(String user, String label, HttpRequest.Builder builder) {
        if (user != null) {
            builder.header("Authorization", "Bearer " + token(user));
        }
        long start = System.nanoTime();
        try {
            HttpResponse<String> res = http.send(builder.timeout(Duration.ofSeconds(15)).build(),
                    HttpResponse.BodyHandlers.ofString());
            double ms = (System.nanoTime() - start) / 1_000_000.0;
            if (label != null) {
                latencies.computeIfAbsent(label, k -> new ArrayList<>()).add(ms);
            }
            JsonNode body = res.body() == null || res.body().isBlank() ? json.nullNode() : json.readTree(res.body());
            return new Response(res.statusCode(), body);
        } catch (IOException e) {
            throw new IllegalStateException("HTTP call failed: " + label, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private String token(String user) {
        return tokens.computeIfAbsent(user, u -> {
            Response r = send(null, null, HttpRequest.newBuilder(uri("/api/auth/login"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(write(Map.of("username", u, "password", password)))));
            if (r.status() != 200) {
                throw new IllegalStateException("Login failed for " + u + ": HTTP " + r.status());
            }
            return r.body().get("token").asText();
        });
    }

    private URI uri(String path) {
        return URI.create(baseUrl + path);
    }

    private String write(Object body) {
        try {
            return json.writeValueAsString(body);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
