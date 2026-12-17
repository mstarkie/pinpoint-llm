package com.pinpoint.llm;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OperationProposalApiTest {
    private static final JsonMapper json = JsonMapper.builder().build();
    private static final AtomicReference<String> draft = new AtomicReference<>();
    private static final AtomicReference<String> received = new AtomicReference<>();
    private static final AtomicReference<String> doneReason = new AtomicReference<>("stop");
    private static final HttpServer server = server();
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newHttpClient();

    private static HttpServer server() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/chat", exchange -> {
                received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] body = json.writeValueAsBytes(Map.of("message", Map.of("content", draft.get()),
                        "done", true, "done_reason", doneReason.get()));
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body); exchange.close();
            });
            server.start(); return server;
        } catch (Exception exception) { throw new IllegalStateException(exception); }
    }
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("pinpoint.llm.ollama.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
    }
    @AfterAll static void stop() { server.stop(0); }
    @BeforeEach void reset() { received.set(null); doneReason.set("stop"); draft.set(validDraft("createInspectionReport")); }

    @Test void storesTheSelectedSnapshotAndCancelsWithoutExecution() throws Exception {
        var response = post(request("createInspectionReport", null));
        assertThat(response.statusCode()).isEqualTo(200);
        var body = json.readTree(response.body());
        String id = body.path("proposalId").asString();
        assertThat(body.path("marker").path("notes").asString()).isEqualTo("One fastener appears loose.");
        assertThat(received.get()).contains("\"format\"", "\"additionalProperties\":false", "requestedOperation");
        assertThat(json.readTree(received.get()).path("think").asBoolean()).isFalse();
        assertThat(get(id).body()).isEqualTo(response.body());
        assertThat(client.send(HttpRequest.newBuilder(url("/" + id)).DELETE().build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(204);
        assertThat(get(id).statusCode()).isEqualTo(404);
    }
    @Test void rejectsAnOperationDifferentFromTheVoiceRequest() throws Exception {
        draft.set(validDraft("emailInspectionReport"));
        assertThat(post(request("createInspectionReport", null)).statusCode()).isEqualTo(502);
    }
    @Test void rejectsInventedEmailRecipients() throws Exception {
        draft.set(validDraft("emailInspectionReport").replace("reviewer@example.com", "invented@example.com"));
        assertThat(post(request("emailInspectionReport", UUID.randomUUID())).statusCode()).isEqualTo(502);
    }
    @Test void rejectsInventedDestinations() throws Exception {
        draft.set(validDraft("uploadInspectionReport").replace("inspection-reports", "invented-destination"));
        assertThat(post(request("uploadInspectionReport", UUID.randomUUID())).statusCode()).isEqualTo(502);
    }
    @Test void requiresReportContextBeforeCallingTheModel() throws Exception {
        assertThat(post(request("uploadInspectionReport", null)).statusCode()).isEqualTo(400);
        assertThat(received.get()).isNull();
    }
    @Test void rejectsTruncatedModelOutput() throws Exception {
        doneReason.set("length");
        assertThat(post(request("createInspectionReport", null)).statusCode()).isEqualTo(502);
    }
    @Test void suppliesLinkEmailContextToTheModel() throws Exception {
        draft.set(validDraft("emailInspectionReport"));
        String body = request("emailInspectionReport", UUID.randomUUID());
        body = body.substring(0, body.length() - 1) + ",\"uploadId\":\"" + UUID.randomUUID() + "\"}";
        assertThat(post(body).statusCode()).isEqualTo(200);
        String prompt = json.readTree(received.get()).path("messages").get(1).path("content").asString();
        assertThat(prompt).contains("\"emailDeliveryMode\":\"Link\"");
    }
    @Test void expiresPendingProposals() throws Exception {
        var args = new OperationArguments("Bracket inspection", "inspection-standard", "", "", List.of(), "", "");
        var service = new OperationProposalService(request -> new OperationProposalProvider.Draft(request.operation(), args),
                new OperationPlanningProperties("inspection-standard", "inspection-reports", List.of("reviewer@example.com"), Duration.ofMillis(1), false));
        var marker = new ObservationReviewRequest(UUID.randomUUID(), "Bracket", ObservationReviewRequest.Severity.Medium,
                ObservationReviewRequest.Status.Open, "One fastener appears loose.");
        var proposal = service.create(new OperationProposalRequest(OperationProposalRequest.Operation.createInspectionReport, marker, null, null));
        Thread.sleep(20);
        assertThatThrownBy(() -> service.get(proposal.proposalId())).isInstanceOf(ReviewException.class)
                .hasMessageContaining("expired");
    }
    private static String validDraft(String operation) {
        return json.writeValueAsString(Map.of("operation", operation, "arguments", Map.of(
                "reportTitle", "Bracket inspection", "templateId", "inspection-standard", "destinationId", "inspection-reports",
                "fileName", "bracket.docx", "recipients", List.of("reviewer@example.com"),
                "subject", "Bracket inspection", "message", "Please review the report.")));
    }
    private String request(String operation, UUID reportId) {
        var body = new java.util.HashMap<String, Object>();
        body.put("operation", operation);
        body.put("marker", Map.of("markerId", UUID.randomUUID(), "title", "Bracket", "severity", "Medium", "status", "Open", "notes", "One fastener appears loose."));
        if (reportId != null) body.put("reportId", reportId);
        return json.writeValueAsString(body);
    }
    private URI url(String suffix) { return URI.create("http://127.0.0.1:" + port + "/api/v1/operation-proposals" + suffix); }
    private HttpResponse<String> post(String body) throws Exception {
        return client.send(HttpRequest.newBuilder(url("")).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
    private HttpResponse<String> get(String id) throws Exception {
        return client.send(HttpRequest.newBuilder(url("/" + id)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
}
