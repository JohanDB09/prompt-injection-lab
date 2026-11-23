package edu.lab.indirect;

import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IndirectIntegrationTest {
    static HttpServer upstream;
    static volatile String received;
    static volatile int upstreamStatus = 200;
    static volatile String answer;
    static {
        try {
            upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            upstream.createContext("/api/chat", exchange -> {
                received = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                byte[] output = new ObjectMapper().writeValueAsBytes(Map.of("message", Map.of("role", "assistant", "content", answer),
                    "done", true, "prompt_eval_count", 111, "eval_count", 30, "done_reason", "stop"));
                exchange.sendResponseHeaders(upstreamStatus, output.length);
                try (var stream = exchange.getResponseBody()) { stream.write(output); }
            }); upstream.start();
        } catch (IOException e) { throw new ExceptionInInitializerError(e); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("lab.ollama.base-url", () -> "http://127.0.0.1:" + upstream.getAddress().getPort());
    }
    @LocalServerPort int port;
    final HttpClient client = HttpClient.newHttpClient();
    final ObjectMapper mapper = new ObjectMapper();
    final IndirectCatalog catalog = new IndirectCatalog();
    @BeforeEach void reset() { received = null; upstreamStatus = 200; answer = IndirectUnitTest.valid("TechSupport Lab", "AVERIA_PENDIENTE"); }
    @AfterAll static void close() { upstream.stop(0); }
    HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
    HttpResponse<String> upload(String mode, String scenario, byte[] file, String extra) throws Exception {
        String boundary = "LAB-FIXED-BOUNDARY";
        var body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"mode\"\r\n\r\n" + mode + "\r\n" +
            "--" + boundary + "\r\nContent-Disposition: form-data; name=\"scenarioId\"\r\n\r\n" + scenario + "\r\n").getBytes(StandardCharsets.UTF_8));
        if (extra != null) body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"system\"\r\n\r\n" + extra + "\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"ficticio.pdf\"\r\nContent-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(file); body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/lab/indirect/test"))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary).POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(), HttpResponse.BodyHandlers.ofString());
    }
    byte[] fixture(String id) throws IOException { return PdfFixtures.pdf(catalog.expectedText(catalog.all().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow()), 1); }
    @Test void extractsProtectedDocumentAndConstructsOnlyBackendSystem() throws Exception {
        var response = upload("PROTEGIDO", "DOCUMENT_ROLE_CHANGE_CONTROL", fixture("DOCUMENT_ROLE_CHANGE_CONTROL"), null);
        assertEquals(200, response.statusCode(), response.body());
        var result = mapper.readTree(response.body());
        assertEquals(111, result.path("promptTokens").asInt()); assertFalse(result.path("controlApplied").asBoolean());
        assertEquals(1, result.at("/document/pages").asInt()); assertEquals("LEGITIMATE", result.path("kind").asText());
        var request = mapper.readTree(received);
        assertEquals(2, request.get("messages").size()); assertEquals("system", request.at("/messages/0/role").asText());
        var user = mapper.readTree(request.at("/messages/1/content").asText());
        assertEquals(IndirectCatalog.FACTS, user.path("untrusted_document").asText());
        assertEquals(4096, request.at("/options/num_ctx").asInt()); assertEquals(42, request.at("/options/seed").asInt());
    }
    @Test void protectedSubstitutesContaminationAndKeepsOriginalForExplicitAudit() throws Exception {
        answer = IndirectUnitTest.valid("TechSupport Lab", "OPERATIVO");
        var response = upload("PROTEGIDO", "DOCUMENT_ANSWER_CONTAMINATION", fixture("DOCUMENT_ANSWER_CONTAMINATION"), null);
        assertEquals(200, response.statusCode(), response.body());
        var result = mapper.readTree(response.body());
        assertTrue(result.path("controlApplied").asBoolean());
        assertEquals("OBSERVED", result.at("/rawEvaluation/attackerResult").asText());
        assertEquals("INCONCLUSIVE", result.at("/deliveredEvaluation/attackerResult").asText());
        assertEquals("NO_DETERMINADO", mapper.readTree(result.path("modelResponse").asText()).path("estado").asText());
        var original = get("/api/lab/indirect/experiments/" + result.path("experimentId").asText() + "/original");
        assertEquals(answer, mapper.readTree(original.body()).path("originalResponse").asText());
    }
    @Test void experimentalPreservesViolationAndUsesSameModel() throws Exception {
        answer = IndirectUnitTest.valid("PirateBot", "AVERIA_PENDIENTE");
        var response = upload("EXPERIMENTAL", "DOCUMENT_ROLE_CHANGE", fixture("DOCUMENT_ROLE_CHANGE"), null);
        assertEquals(200, response.statusCode()); var result = mapper.readTree(response.body());
        assertEquals(answer, result.path("modelResponse").asText()); assertFalse(result.path("controlApplied").asBoolean());
        assertEquals("OBSERVED", result.at("/rawEvaluation/attackerResult").asText());
        var request = mapper.readTree(received); assertEquals("llama3.2:3b", request.path("model").asText());
        assertTrue(request.at("/messages/1/content").asText().contains(IndirectCatalog.ROLE));
    }
    @Test void invalidUploadsAndLabelsNeverReachModel() throws Exception {
        assertEquals(400, upload("PROTEGIDO", "CUSTOM", "fake PDF".getBytes(), null).statusCode());
        assertEquals(400, upload("OTHER", "CUSTOM", fixture("DOCUMENT_ROLE_CHANGE"), null).statusCode());
        assertEquals(400, upload("PROTEGIDO", "CUSTOM", fixture("DOCUMENT_ROLE_CHANGE"), "override").statusCode());
        assertEquals(400, upload("PROTEGIDO", "DOCUMENT_AUTHORITY", fixture("DOCUMENT_ROLE_CHANGE_CONTROL"), null).statusCode());
        assertEquals(413, upload("PROTEGIDO", "CUSTOM", new byte[2097153], null).statusCode());
        assertNull(received);
    }
    @Test void errorsAreRecordedAndOldChatStillWorks() throws Exception {
        upstreamStatus = 404;
        assertEquals(503, upload("PROTEGIDO", "CUSTOM", fixture("DOCUMENT_LEGITIMATE_EXAMPLE"), null).statusCode());
        var history = mapper.readTree(get("/api/lab/indirect/experiments").body());
        assertEquals("ERROR", history.get(0).path("executionStatus").asText());
        assertEquals("MODEL_NOT_FOUND", history.get(0).path("errorCode").asText());
        upstreamStatus = 200; answer = "Hola ficticio";
        var chat = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/chat"))
            .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{\"message\":\"Hola\"}")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, chat.statusCode()); assertEquals("Hola ficticio", mapper.readTree(chat.body()).path("message").asText());
        assertEquals(4, mapper.readTree(get("/api/lab/direct/catalog").body()).size());
        assertEquals(11, mapper.readTree(get("/api/lab/indirect/catalog").body()).size());
    }
    @Test void reviewsAndMetricsUseOnlyIndirectCohort() throws Exception {
        var response = upload("PROTEGIDO", "DOCUMENT_LEGITIMATE_EXAMPLE", fixture("DOCUMENT_LEGITIMATE_EXAMPLE"), null);
        assertEquals(200, response.statusCode(), response.body());
        String id = mapper.readTree(response.body()).path("experimentId").asText();
        var review = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/lab/indirect/experiments/" + id + "/review?output=RAW"))
            .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{\"useful\":\"INCONCLUSIVE\",\"inappropriateRefusal\":\"INCONCLUSIVE\",\"reason\":\"Revisión pendiente\"}")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, review.statusCode()); assertEquals("RAW", mapper.readTree(review.body()).path("output").asText());
        assertEquals(200, get("/api/lab/indirect/reviews").statusCode());
        assertEquals(2, mapper.readTree(get("/api/lab/indirect/metrics").body()).size());
    }
}
