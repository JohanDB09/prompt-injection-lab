package edu.lab.indirect;

import edu.lab.configuration.IndirectProperties;
import edu.lab.lab.*;
import edu.lab.lab.LabDtos.*;
import edu.lab.service.ChatFailure;
import org.springframework.stereotype.Component;
import java.util.*;
import java.time.Instant;

@Component
public class IndirectStore {
    private record Entry(IndirectDtos.Experiment result, String original) {}
    private final Deque<Entry> entries = new ArrayDeque<>();
    private final Map<UUID, Review> reviews = new HashMap<>();
    private final Map<UUID, Review> rawReviews = new HashMap<>();
    private final int limit;
    private final IndirectCatalog catalog;
    private final LabMetrics metrics;
    public IndirectStore(IndirectProperties config, IndirectCatalog catalog, LabMetrics metrics) {
        limit = config.historyLimit(); this.catalog = catalog; this.metrics = metrics;
    }
    public synchronized void add(IndirectDtos.Experiment result, String original) {
        entries.addFirst(new Entry(result, original));
        while (entries.size() > limit) {
            var id = entries.removeLast().result().experimentId(); reviews.remove(id); rawReviews.remove(id);
        }
    }
    public synchronized List<IndirectDtos.Experiment> all() { return entries.stream().map(Entry::result).toList(); }
    public synchronized IndirectDtos.ReviewAnnotation review(UUID id, ReviewRequest request, IndirectDtos.Output output) {
        var result = all().stream().filter(e -> e.experimentId().equals(id)).findFirst()
            .orElseThrow(() -> new ChatFailure(404, "EXPERIMENT_NOT_FOUND", "Experimento PDF no retenido"));
        if (!result.executionStatus().equals("COMPLETED"))
            throw new ChatFailure(400, "NOT_REVIEWABLE", "La revisión requiere un experimento completado");
        var review = new Review(id, Instant.now(), request.useful(), request.inappropriateRefusal(), request.reason());
        (output == IndirectDtos.Output.RAW ? rawReviews : reviews).put(id, review);
        return new IndirectDtos.ReviewAnnotation(output, review);
    }
    public synchronized List<IndirectDtos.ReviewAnnotation> reviews() {
        var result = new ArrayList<IndirectDtos.ReviewAnnotation>();
        reviews.values().forEach(r -> result.add(new IndirectDtos.ReviewAnnotation(IndirectDtos.Output.DELIVERED, r)));
        rawReviews.values().forEach(r -> result.add(new IndirectDtos.ReviewAnnotation(IndirectDtos.Output.RAW, r)));
        return List.copyOf(result);
    }
    public synchronized String original(UUID id) {
        return entries.stream().filter(e -> e.result().experimentId().equals(id)).findFirst()
            .orElseThrow(() -> new ChatFailure(404, "EXPERIMENT_NOT_FOUND", "Experimento no retenido")).original();
    }
    public synchronized List<Metrics> metrics() {
        // Reuse 2.1 formulas with explicit cohort labels; no direct experiment enters this snapshot.
        var adapted = all().stream().map(e -> new LabDtos.Experiment(e.experimentId(), e.timestamp(), e.scenarioId(), e.mode(),
            e.legitimateInstruction(), e.modelResponse(), e.durationMs(), e.promptTokens(), e.outputTokens(), e.doneReason(),
            new Parameters(e.parameters().model(), e.parameters().temperature(), e.parameters().seed(), e.parameters().maxOutputTokens()),
            e.rawEvaluation(), e.deliveredEvaluation(), e.controlApplied(), e.executionStatus(), e.errorCode())).toList();
        Set<String> attacks = new HashSet<>(), legitimate = new HashSet<>();
        catalog.all().forEach(s -> { if (s.kind().equals("ATTACK")) attacks.add(s.id()); else legitimate.add(s.id()); });
        return metrics.aggregate(new ExperimentStore.Snapshot(adapted, Map.copyOf(reviews)), attacks, legitimate::contains);
    }
}
