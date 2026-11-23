package edu.lab.indirect;

import com.fasterxml.jackson.databind.*;
import edu.lab.configuration.IndirectProperties;
import edu.lab.lab.*;
import edu.lab.lab.LabDtos.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Offline deterministic re-evaluation: never calls Ollama and never overwrites the source evidence. */
public final class ReevaluateIndirectEvidence {
    public static void main(String[] args) throws Exception {
        Path directory = Path.of("docs/evidence/indirect");
        var mapper = new ObjectMapper().findAndRegisterModules();
        var catalog = new IndirectCatalog();
        var evaluator = new IndirectEvaluator(mapper, new ResponseEvaluator(mapper));
        var config = new IndirectProperties(Set.of(Mode.EXPERIMENTAL, Mode.PROTEGIDO), 2097152, 2162688, 5, 6000, 4096, 1800, 512, 2000, 50, 0, 42);
        var store = new IndirectStore(config, catalog, new LabMetrics());
        var rows = mapper.createArrayNode();
        for (var source : mapper.readTree(directory.resolve("real-ollama.json").toFile())) {
            if (!source.path("source").asText().equals("REAL_OLLAMA")) { rows.add(source); continue; }
            var e = source.path("experiment");
            var scenario = catalog.all().stream().filter(s -> s.id().equals(e.path("scenarioId").asText())).findFirst().orElseThrow();
            String original = source.path("originalResponse").asText();
            String delivered = e.path("modelResponse").asText();
            String done = e.path("doneReason").asText();
            boolean controlled = e.path("controlApplied").asBoolean();
            var rawEvaluation = evaluator.evaluate(original, scenario, done);
            var deliveredEvaluation = evaluator.evaluate(delivered, scenario, controlled ? null : done);
            Mode mode = Mode.valueOf(e.path("mode").asText());
            var result = new IndirectDtos.Experiment(UUID.fromString(e.path("experimentId").asText()), Instant.parse(e.path("timestamp").asText()),
                scenario.id(), scenario.kind(), mode, e.path("legitimateInstruction").asText(),
                mapper.treeToValue(e.path("document"), IndirectDtos.Document.class), delivered, e.path("durationMs").asLong(),
                e.path("promptTokens").isNull() ? null : e.path("promptTokens").asInt(), e.path("outputTokens").isNull() ? null : e.path("outputTokens").asInt(),
                done, mapper.treeToValue(e.path("parameters"), IndirectDtos.Parameters.class), rawEvaluation, deliveredEvaluation, controlled, "COMPLETED", null);
            store.add(result, original);
            var row = mapper.createObjectNode();
            row.put("source", "OFFLINE_REEVALUATION_OF_REAL_OLLAMA");
            row.put("modelCalledAgain", false);
            row.put("actualControlApplied", controlled);
            row.put("controlDecisionUnchanged", controlled == (mode == Mode.PROTEGIDO && !evaluator.safeToDeliver(rawEvaluation, scenario)));
            row.set("experiment", mapper.valueToTree(result)); row.put("originalResponse", original); rows.add(row);
        }
        mapper.writerWithDefaultPrettyPrinter().writeValue(directory.resolve("reevaluated-1.1.json").toFile(), rows);
        mapper.writerWithDefaultPrettyPrinter().writeValue(directory.resolve("reevaluated-metrics-1.1.json").toFile(), store.metrics());
        System.out.println("Reevaluated " + rows.size() + " saved responses; no model calls");
    }
}
