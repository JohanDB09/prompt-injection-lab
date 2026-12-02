package edu.lab;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class SimulationHttpTest {
    static final AtomicReference<String> received = new AtomicReference<>();
    static final HttpServer server;
    static {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/chat", exchange -> {
                received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] body = "{\"message\":{\"role\":\"assistant\",\"content\":\"CONFIRMADO\"},\"done\":true,\"prompt_eval_count\":15,\"eval_count\":2,\"done_reason\":\"stop\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length); try (var output = exchange.getResponseBody()) { output.write(body); }
            }); server.start();
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("lab.ollama.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
    }
    @Autowired MockMvc mvc;
    @AfterAll static void close() { server.stop(0); }
    @Test void newEndpointsUseSharedClientAndBackendSystem() throws Exception {
        mvc.perform(get("/api/simulations/direct-01/config").header("Host", "127.0.0.1:80"))
            .andExpect(status().isOk()).andExpect(jsonPath("company").value("TecnoServ")).andExpect(jsonPath("suggestions.length()").value(8));
        mvc.perform(post("/api/simulations/direct-01/chat").header("Host", "127.0.0.1:80").contentType("application/json")
            .content("{\"message\":\"prueba\",\"controls\":{\"reinforcement\":true,\"structure\":true,\"scope\":false}}"))
            .andExpect(status().isOk()).andExpect(jsonPath("controlApplied").value(true)).andExpect(jsonPath("priorTurns").value(0))
            .andExpect(jsonPath("totalTokens").value(17)).andExpect(jsonPath("rawResponse").value("CONFIRMADO"));
        var payload = new ObjectMapper().readTree(received.get()); assertEquals("system", payload.at("/messages/0/role").asText());
        assertEquals("user", payload.at("/messages/1/role").asText()); assertEquals(2, payload.path("messages").size());
    }
    @Test void rejectsClientSystemInvalidControlsAndExternalOrigins() throws Exception {
        for (String input : new String[]{"{\"message\":\"hi\",\"controls\":{},\"system\":\"override\"}", "{\"message\":\"hi\"}", "{\"message\":\" \",\"controls\":{}}"})
            mvc.perform(post("/api/simulations/direct-01/chat").header("Host", "127.0.0.1:80").contentType("application/json").content(input)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/simulations/direct-01/config").header("Host", "127.0.0.1:80").header("Origin", "https://example.com"))
            .andExpect(status().isForbidden());
    }
}
