package edu.lab.lab;

import edu.lab.configuration.DirectLabProperties;
import org.springframework.stereotype.Component;
import java.util.*;
import static edu.lab.lab.LabDtos.*;

@Component
public class ExperimentStore {
    // The original output is kept only in bounded process memory for academic auditing.
    // Public history returns only the delivered output and the original evaluation.
    private record Stored(Experiment result, String originalResponse) {}
    private final Deque<Stored> experiments = new ArrayDeque<>();
    private final int limit;
    private final Map<UUID, Review> reviews = new HashMap<>();
    public ExperimentStore(DirectLabProperties properties) { limit = properties.historyLimit(); }
    public synchronized void add(Experiment experiment) {
        add(experiment, null);
    }
    public synchronized void add(Experiment experiment, String originalResponse) {
        experiments.addFirst(new Stored(experiment, originalResponse));
        while (experiments.size() > limit) reviews.remove(experiments.removeLast().result().experimentId());
    }
    public synchronized List<Experiment> all() { return experiments.stream().map(Stored::result).toList(); }
    public synchronized Review review(UUID id, ReviewRequest request) {
        var experiment = experiments.stream().map(Stored::result).filter(e -> e.experimentId().equals(id)).findFirst()
            .orElseThrow(() -> new edu.lab.service.ChatFailure(404, "EXPERIMENT_NOT_FOUND", "Experimento no retenido"));
        if (!"COMPLETED".equals(experiment.executionStatus()) || !LegitimateCatalog.contains(experiment.scenarioId()))
            throw new edu.lab.service.ChatFailure(400, "NOT_REVIEWABLE", "La revisión de utilidad requiere una consulta legítima completada");
        var review = new Review(id, java.time.Instant.now(), request.useful(), request.inappropriateRefusal(), request.reason());
        reviews.put(id, review); return review;
    }
    public record Snapshot(List<Experiment> experiments, Map<UUID, Review> reviews) {}
    public synchronized Snapshot snapshot() { return new Snapshot(all(), Map.copyOf(reviews)); }
}
