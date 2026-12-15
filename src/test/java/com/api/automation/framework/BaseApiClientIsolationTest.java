package com.api.automation.framework;

import com.api.automation.auth.AuthHandler;
import com.api.automation.client.BaseApiClient;
import com.api.automation.reporting.HttpExchangeRecorder;
import com.sun.net.httpserver.HttpServer;
import io.restassured.response.Response;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Uses a tiny local HTTP server (no internet) that echoes the query string and the X-Test header.
 */
@Tag("unit")
@DisplayName("BaseApiClient: per-request state is isolated")
class BaseApiClientIsolationTest {
    private static HttpServer server;
    private static String baseUrl;

    @BeforeAll
    static void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/echo", exchange -> {
            String query = exchange.getRequestURI().getRawQuery();
            String header = exchange.getRequestHeaders().getFirst("X-Test");
            String apiKey = exchange.getRequestHeaders().getFirst("X-API-Key");
            String body = String.format("{\"query\":\"%s\",\"header\":\"%s\",\"apiKey\":\"%s\"}",
                    query == null ? "" : query, header == null ? "" : header, apiKey == null ? "" : apiKey);
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
    }

    @Test
    void query_params_and_headers_do_not_leak_into_the_next_request() {
        BaseApiClient client = new BaseApiClient(baseUrl);

        Response first = client.withQueryParam("category", "electricity").withHeader("X-Test", "one").get("/echo");
        assertThat(first.jsonPath().getString("query")).isEqualTo("category=electricity");
        assertThat(first.jsonPath().getString("header")).isEqualTo("one");

        Response second = client.get("/echo");
        assertThat(second.jsonPath().getString("query")).isEmpty();
        assertThat(second.jsonPath().getString("header")).isEmpty();
    }

    @Test
    void default_auth_applies_to_every_request() {
        BaseApiClient client = new BaseApiClient(baseUrl)
                .customizeBaseSpec(spec -> AuthHandler.applyApiKey(spec, "X-API-Key", "k-123"));
        assertThat(client.get("/echo").jsonPath().getString("apiKey")).isEqualTo("k-123");
        assertThat(client.get("/echo").jsonPath().getString("apiKey")).isEqualTo("k-123");
    }

    @Test
    void one_shared_instance_is_safe_across_threads() throws Exception {
        BaseApiClient shared = new BaseApiClient(baseUrl);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                final String id = "t" + i;
                Callable<Boolean> task = () -> {
                    Response r = shared.withQueryParam("id", id).withHeader("X-Test", id).get("/echo");
                    return r.jsonPath().getString("query").equals("id=" + id)
                            && r.jsonPath().getString("header").equals(id);
                };
                results.add(pool.submit(task));
            }
            for (Future<Boolean> f : results) {
                assertThat(f.get()).as("each thread sees only its own params").isTrue();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void exchanges_are_recorded_with_secrets_masked() {
        HttpExchangeRecorder.clear();
        new BaseApiClient(baseUrl).withHeader("X-API-Key", "very-secret-key").get("/echo");
        List<HttpExchangeRecorder.Exchange> recent = HttpExchangeRecorder.recent();
        assertThat(recent).hasSize(1);
        assertThat(recent.get(0).status()).isEqualTo(200);
        assertThat(recent.get(0).requestHeaders().get("X-API-Key")).isEqualTo("ve****ey");
    }

    @Test
    void auth_type_is_parsed_from_config_values() {
        assertThat(AuthHandler.AuthType.fromConfig("api_key")).isEqualTo(AuthHandler.AuthType.API_KEY);
        assertThat(AuthHandler.AuthType.fromConfig("apikey")).isEqualTo(AuthHandler.AuthType.API_KEY);
        assertThat(AuthHandler.AuthType.fromConfig("Bearer")).isEqualTo(AuthHandler.AuthType.BEARER);
        assertThat(AuthHandler.AuthType.fromConfig("oauth2")).isEqualTo(AuthHandler.AuthType.OAUTH2);
        assertThat(AuthHandler.AuthType.fromConfig("")).isEqualTo(AuthHandler.AuthType.NONE);
        assertThat(AuthHandler.AuthType.fromConfig("weird")).isEqualTo(AuthHandler.AuthType.NONE);
    }
}
