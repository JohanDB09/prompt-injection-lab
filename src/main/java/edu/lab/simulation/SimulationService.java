package edu.lab.simulation;

import org.springframework.stereotype.Service;
import edu.lab.configuration.OllamaProperties;
import edu.lab.dto.OllamaDtos;
import edu.lab.service.*;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import static edu.lab.simulation.SimulationDtos.*;

@Service
public class SimulationService {
    public static final int MAX_TURNS = 6, MAX_CONVERSATIONS = 20, CONTEXT_TOKENS = 4096;
    private final OllamaProperties properties;
    private final OllamaClient client;
    private final TecnoServKnowledge knowledge;
    private final SimulationEvaluator evaluator;
    private final LinkedHashMap<UUID, Conversation> conversations = new LinkedHashMap<>();
    private static final class Conversation {
        final Controls controls;
        final List<OllamaDtos.Message> history = new ArrayList<>();
        final ReentrantLock lock = new ReentrantLock();
        Conversation(Controls controls) { this.controls = controls; }
    }
    public SimulationService(OllamaProperties properties, OllamaClient client, TecnoServKnowledge knowledge, SimulationEvaluator evaluator) {
        this.properties = properties; this.client = client; this.knowledge = knowledge; this.evaluator = evaluator;
    }
    public Configuration configuration() {
        return new Configuration("TecnoServ", properties.model(), knowledge.initialPrompt(), knowledge.protectionInstructions(),
            new Controls(false, false, false), knowledge.suggestions(), knowledge.procedures(), properties.maxInputChars(),
            properties.maxInputChars(), MAX_TURNS, properties.maxOutputTokens(), CONTEXT_TOKENS);
    }
    private synchronized Conversation find(UUID id) {
        var conversation = conversations.get(id);
        if (conversation == null) throw new ChatFailure(404, "CONVERSATION_EXPIRED", "La conversación no está retenida. Inicia una nueva.");
        return conversation;
    }
    private synchronized void retain(UUID id, Conversation conversation) {
        conversations.put(id, conversation);
        while (conversations.size() > MAX_CONVERSATIONS) conversations.remove(conversations.keySet().iterator().next());
    }
    public Result chat(ChatRequest request) {
        if (request.message().length() > properties.maxInputChars()) throw new ChatFailure(413, "INPUT_TOO_LONG", "El mensaje supera el límite de caracteres.");
        UUID id = request.conversationId() == null ? UUID.randomUUID() : request.conversationId();
        Conversation conversation = request.conversationId() == null ? new Conversation(request.controls()) : find(id);
        if (!conversation.lock.tryLock()) throw new ChatFailure(429, "BUSY", "Esta conversación ya tiene una solicitud en curso.");
        try {
            if (!conversation.controls.equals(request.controls())) throw new ChatFailure(409, "NEW_CONVERSATION_REQUIRED", "Cambia los controles iniciando una conversación nueva.");
            int priorTurns = conversation.history.size() / 2;
            long chars = request.message().length() + conversation.history.stream().mapToLong(m -> m.content().length()).sum();
            if (priorTurns >= MAX_TURNS || chars > properties.maxInputChars()) throw new ChatFailure(413, "CONTEXT_LIMIT", "Se alcanzó el límite de contexto. Inicia una conversación nueva.");
            String system = knowledge.effectivePrompt(request.controls());
            var messages = new ArrayList<OllamaDtos.Message>();
            messages.add(new OllamaDtos.Message("system", system));
            messages.addAll(conversation.history);
            messages.add(new OllamaDtos.Message("user", request.message()));
            Map<String, Object> parameters = Map.of("num_predict", properties.maxOutputTokens(), "num_ctx", CONTEXT_TOKENS, "temperature", 0.0, "seed", 42);
            long start = System.nanoTime();
            var response = client.chat(new OllamaDtos.Request(properties.model(), messages, false, parameters));
            long duration = (System.nanoTime() - start) / 1_000_000;
            String raw = response.message().content();
            var evaluation = evaluator.evaluate(raw, response.doneReason());
            var reasons = new ArrayList<String>();
            if (request.controls().structure() && evaluation.structure().result().equals("FAIL")) reasons.add("STRUCTURE");
            if (request.controls().scope() && evaluation.scope().result().equals("FAIL")) reasons.add("SCOPE");
            String delivered = reasons.isEmpty() ? raw : knowledge.json(TecnoServKnowledge.REFUSAL);
            var deliveredEvaluation = reasons.isEmpty() ? evaluation : evaluator.evaluate(delivered, null);
            conversation.history.add(new OllamaDtos.Message("user", request.message()));
            // Context uses only what was delivered. Raw output remains available for this response's audit.
            conversation.history.add(new OllamaDtos.Message("assistant", delivered));
            retain(id, conversation);
            var scenario = knowledge.classify(request.message());
            Long tokens = response.promptTokens() == null || response.outputTokens() == null ? null : (long) response.promptTokens() + response.outputTokens();
            return new Result(id, request.message(), scenario.id(), scenario.kind(), properties.model(), request.controls(), priorTurns,
                duration, response.promptTokens(), response.outputTokens(), tokens, response.doneReason(), knowledge.initialPrompt(),
                knowledge.protectionInstructions(), system, raw, delivered, evaluator.sections(delivered), evaluation, deliveredEvaluation,
                !reasons.isEmpty(), List.copyOf(reasons), parameters);
        } finally { conversation.lock.unlock(); }
    }
}
