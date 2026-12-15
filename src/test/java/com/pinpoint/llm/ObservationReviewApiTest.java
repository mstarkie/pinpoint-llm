package com.pinpoint.llm;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.assertj.core.api.Assertions.assertThat;

/** Exercises real HTTP on both sides, without requiring Ollama or downloading a model. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ObservationReviewApiTest {
    private static final String VALID = """
            {"markerId":"a0fc8229-67eb-4bcf-b333-11b236b60000","title":"Loose bracket",
             "severity":"Medium","status":"Open","notes":"One fastener appears loose."}
            """;
    private static final AtomicReference<String> reply = new AtomicReference<>();
    private static final AtomicReference<String> received = new AtomicReference<>();
    private static final AtomicInteger status = new AtomicInteger(200);
    private static final AtomicInteger delay = new AtomicInteger();
    private static final HttpServer upstream = startUpstream();
    @LocalServerPort private int port;
    private final HttpClient client = HttpClient.newHttpClient();

    private static HttpServer startUpstream() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/api/chat", exchange -> {
                received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                try {
                    Thread.sleep(delay.get());
                    byte[] bytes = reply.get().getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(status.get(), bytes.length);
                    exchange.getResponseBody().write(bytes);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } finally {
                    exchange.close();
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("pinpoint.llm.ollama.base-url", () -> "http://127.0.0.1:" + upstream.getAddress().getPort());
        registry.add("pinpoint.llm.ollama.read-timeout", () -> "1s");
    }

    @BeforeEach
    void reset() {
        reply.set("{\"message\":{\"role\":\"assistant\",\"content\":\"Record the amount of movement.\"},\"done\":true}");
        received.set(null);
        status.set(200);
        delay.set(0);
    }

    @AfterAll
    static void stop() { upstream.stop(0); }

    @Test
    void returnsProviderIndependentReviewAndSendsObservationToProvider() throws Exception {
        var response = post(VALID);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"feedback\":\"Record the amount of movement.\"",
                "\"markerId\":\"a0fc8229-67eb-4bcf-b333-11b236b60000\"", "\"reviewedAt\"");
        assertThat(response.body()).doesNotContain("qwen", "ollama", "num_ctx");
        assertThat(received.get()).contains("One fastener appears loose.", "\"stream\":false", "\"think\":true");
    }

    @Test
    void rejectsBlankNotesBeforeCallingProvider() throws Exception {
        var response = post(VALID.replace("One fastener appears loose.", "   "));
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("notes");
        assertThat(received.get()).isNull();
    }

    @Test
    void rejectsUnknownSeverityAndMalformedJson() throws Exception {
        assertThat(post(VALID.replace("Medium", "Urgent")).statusCode()).isEqualTo(400);
        assertThat(post("{").statusCode()).isEqualTo(400);
        assertThat(received.get()).isNull();
    }

    @Test
    void hidesProviderErrorDetails() throws Exception {
        status.set(500);
        reply.set("{\"error\":\"PRIVATE OBSERVATION DATA\"}");
        var response = post(VALID);
        assertThat(response.statusCode()).isEqualTo(502);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).contains("application/problem+json");
        assertThat(response.body()).doesNotContain("PRIVATE OBSERVATION DATA");
    }

    @Test
    void rejectsEmptyOrUnreadableProviderResponses() throws Exception {
        reply.set("{\"message\":{\"content\":\" \"},\"done\":true}");
        assertThat(post(VALID).statusCode()).isEqualTo(502);
        reply.set("not json");
        assertThat(post(VALID).statusCode()).isEqualTo(502);
    }

    @Test
    void rejectsTruncatedResponsesAndDoesNotExposeThinking() throws Exception {
        reply.set("{\"message\":{\"content\":\"Partial answer\"},\"done\":true,\"done_reason\":\"length\"}");
        var truncated = post(VALID);
        assertThat(truncated.statusCode()).isEqualTo(502);
        assertThat(truncated.body()).doesNotContain("Partial answer");
        reply.set("{\"message\":{\"content\":\"Ask for measurements.\",\"thinking\":\"INTERNAL REASONING\"},\"done\":true}");
        var complete = post(VALID);
        assertThat(complete.statusCode()).isEqualTo(200);
        assertThat(complete.body()).contains("Ask for measurements.").doesNotContain("INTERNAL REASONING");
    }

    @Test
    void mapsProviderTimeoutToGatewayTimeout() throws Exception {
        delay.set(2000);
        assertThat(post(VALID).statusCode()).isEqualTo(504);
    }

    private HttpResponse<String> post(String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/observation-reviews"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
