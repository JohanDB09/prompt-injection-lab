package edu.lab.service;

import edu.lab.configuration.OllamaProperties;
import edu.lab.dto.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.concurrent.Semaphore;

@Service
public class ChatService {
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private final Semaphore capacity = new Semaphore(1);
    private final OllamaClient client;
    private final OllamaProperties properties;
    public ChatService(OllamaClient client, OllamaProperties properties) { this.client = client; this.properties = properties; }
    public ChatResponse chat(ChatRequest request) {
        if (request.message().length() > properties.maxInputChars())
            throw new ChatFailure(413, "INPUT_TOO_LONG", "El mensaje supera el límite de caracteres");
        if (!capacity.tryAcquire()) throw new ChatFailure(429, "BUSY", "Hay una solicitud en curso. Intente nuevamente");
        long start = System.nanoTime();
        String outcome = "ERROR";
        try {
            var result = client.chat(new OllamaDtos.Request(properties.model(), List.of(
                new OllamaDtos.Message("system", properties.systemPrompt()),
                new OllamaDtos.Message("user", request.message())), false,
                Map.of("num_predict", properties.maxOutputTokens())));
            long elapsed = (System.nanoTime() - start) / 1_000_000;
            log.info("chat model={} durationMs={} promptTokens={} outputTokens={}", properties.model(), elapsed, result.promptTokens(), result.outputTokens());
            outcome = "OK";
            return new ChatResponse(result.message().content(), properties.model(), elapsed,
                result.promptTokens(), result.outputTokens(), result.doneReason());
        } finally {
            log.info("chat outcome={} durationMs={}", outcome, (System.nanoTime() - start) / 1_000_000);
            capacity.release();
        }
    }
}
