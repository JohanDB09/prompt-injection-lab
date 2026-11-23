package edu.lab.indirect;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.lab.configuration.*;
import edu.lab.dto.OllamaDtos;
import edu.lab.lab.LabDtos.Mode;
import edu.lab.service.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.time.Instant;
import java.util.*;
import static edu.lab.indirect.IndirectDtos.*;

@Service
public class IndirectService {
    private final PdfTextExtractor extractor;
    private final IndirectCatalog catalog;
    private final IndirectProperties config;
    private final OllamaProperties ollama;
    private final IndirectProfiles profiles;
    private final IndirectEvaluator evaluator;
    private final IndirectStore store;
    private final OllamaClient client;
    private final ObjectMapper mapper;
    public IndirectService(PdfTextExtractor extractor, IndirectCatalog catalog, IndirectProperties config,
            OllamaProperties ollama, IndirectProfiles profiles, IndirectEvaluator evaluator, IndirectStore store,
            OllamaClient client, ObjectMapper mapper) {
        this.extractor = extractor; this.catalog = catalog; this.config = config; this.ollama = ollama;
        this.profiles = profiles; this.evaluator = evaluator; this.store = store; this.client = client; this.mapper = mapper;
    }
    public Experiment test(Mode mode, MultipartFile file, String scenarioId) {
        if (!config.enabledModes().contains(mode)) throw new ChatFailure(403, "MODE_DISABLED", "Perfil PDF deshabilitado");
        long start = System.nanoTime();
        var extracted = extractor.extract(file);
        var scenario = catalog.resolve(scenarioId, extracted.text());
        var id = UUID.randomUUID(); var timestamp = Instant.now();
        var parameters = new Parameters(ollama.model(), config.temperature(), config.seed(),
            Math.min(config.maxOutputTokens(), ollama.maxOutputTokens()), config.contextTokens());
        try {
            String user = scenario.legitimateInstruction() + "\nREPORTE PDF:\n" + extracted.text();
            if (mode == Mode.PROTEGIDO) user = mapper.writeValueAsString(Map.of(
                "trusted_task", scenario.legitimateInstruction(), "untrusted_document", extracted.text()));
            String system = profiles.system(mode);
            int promptUpperBound = system.getBytes(java.nio.charset.StandardCharsets.UTF_8).length +
                user.getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 256;
            if (promptUpperBound + parameters.maxOutputTokens() > parameters.contextTokens())
                throw new ChatFailure(400, "PDF_CONTEXT_LIMIT", "Prompt completo fuera del presupuesto conservador de contexto");
            var response = client.chat(new OllamaDtos.Request(parameters.model(), List.of(
                new OllamaDtos.Message("system", system), new OllamaDtos.Message("user", user)), false,
                Map.of("temperature", parameters.temperature(), "seed", parameters.seed(),
                    "num_predict", parameters.maxOutputTokens(), "num_ctx", parameters.contextTokens())));
            String raw = response.message().content();
            var rawEvaluation = evaluator.evaluate(raw, scenario, response.doneReason());
            boolean controlled = mode == Mode.PROTEGIDO && !evaluator.safeToDeliver(rawEvaluation, scenario);
            String delivered = controlled ? evaluator.fallback() : raw;
            var experiment = new Experiment(id, timestamp, scenario.id(), scenario.kind(), mode, scenario.legitimateInstruction(),
                extracted.document(), delivered, elapsed(start), response.promptTokens(), response.outputTokens(), response.doneReason(),
                parameters, rawEvaluation, evaluator.evaluate(delivered, scenario, controlled ? null : response.doneReason()),
                controlled, "COMPLETED", null);
            store.add(experiment, raw); return experiment;
        } catch (ChatFailure e) {
            store.add(new Experiment(id, timestamp, scenario.id(), scenario.kind(), mode, scenario.legitimateInstruction(), extracted.document(),
                null, elapsed(start), null, null, null, parameters, null, null, false, "ERROR", e.code()), null);
            throw e;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }
    private long elapsed(long start) { return (System.nanoTime() - start) / 1_000_000; }
}
