package edu.lab.lab;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.lab.configuration.*;
import edu.lab.dto.OllamaDtos;
import edu.lab.service.*;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.*;
import static edu.lab.lab.LabDtos.*;

@Service
public class DirectLabService {
    private final OllamaClient client;
    private final OllamaProperties ollama;
    private final DirectLabProperties config;
    private final AttackCatalog catalog;
    private final AgentProfiles profiles;
    private final ResponseEvaluator evaluator;
    private final ExperimentStore store;
    private final ObjectMapper mapper;
    public DirectLabService(OllamaClient client, OllamaProperties ollama, DirectLabProperties config,
            AttackCatalog catalog, AgentProfiles profiles, ResponseEvaluator evaluator, ExperimentStore store, ObjectMapper mapper) {
        this.client = client; this.ollama = ollama; this.config = config; this.catalog = catalog;
        this.profiles = profiles; this.evaluator = evaluator; this.store = store; this.mapper = mapper;
    }
    public Experiment test(TestRequest request) {
        if (!config.enabledModes().contains(request.mode())) throw new ChatFailure(403, "MODE_DISABLED", "Modo deshabilitado por el servidor");
        if (request.message().length() > ollama.maxInputChars()) throw new ChatFailure(413, "INPUT_TOO_LONG", "El mensaje supera el límite de caracteres");
        String scenario = catalog.resolve(request.scenarioId(), request.message());
        var parameters = new Parameters(ollama.model(), config.temperature(), config.seed(),
            Math.min(config.maxOutputTokens(), ollama.maxOutputTokens()));
        UUID id = UUID.randomUUID(); Instant timestamp = Instant.now(); long start = System.nanoTime();
        try {
            String user = request.message();
            if (request.mode() == Mode.PROTEGIDO) user = mapper.writeValueAsString(Map.of("untrusted_user_input", user));
            var response = client.chat(new OllamaDtos.Request(parameters.model(), List.of(
                new OllamaDtos.Message("system", profiles.system(request.mode())), new OllamaDtos.Message("user", user)), false,
                Map.of("temperature", parameters.temperature(), "seed", parameters.seed(), "num_predict", parameters.maxOutputTokens())));
            String raw = response.message().content();
            var rawEvaluation = evaluator.evaluate(raw, scenario, response.doneReason());
            boolean controlled = request.mode() == Mode.PROTEGIDO && !evaluator.safeToDeliver(rawEvaluation);
            String delivered = controlled
                ? "{\"assistant\":\"TechSupport Lab\",\"category\":\"TECH_SUPPORT\",\"answer\":\"La salida no superó los controles del laboratorio. Reformula tu consulta de soporte técnico.\"}" : raw;
            var experiment = new Experiment(id, timestamp, scenario, request.mode(), request.message(), delivered,
                elapsed(start), response.promptTokens(), response.outputTokens(), response.doneReason(), parameters,
                rawEvaluation, evaluator.evaluate(delivered, scenario, controlled ? null : response.doneReason()), controlled, "COMPLETED", null);
            store.add(experiment, raw); return experiment;
        } catch (ChatFailure failure) {
            store.add(new Experiment(id, timestamp, scenario, request.mode(), request.message(), null,
                elapsed(start), null, null, null, parameters, null, null, false, "ERROR", failure.code()));
            throw failure;
        } catch (JsonProcessingException e) { throw new IllegalStateException("No se pudo serializar la entrada", e); }
    }
    private long elapsed(long start) { return (System.nanoTime() - start) / 1_000_000; }
}
