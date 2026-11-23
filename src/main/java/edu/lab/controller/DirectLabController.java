package edu.lab.controller;

import edu.lab.lab.*;
import edu.lab.configuration.DirectLabProperties;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static edu.lab.lab.LabDtos.*;

@RestController
@RequestMapping(value = "/api/lab/direct", produces = "application/json;charset=UTF-8")
public class DirectLabController {
    private final DirectLabService service;
    private final AttackCatalog catalog;
    private final ExperimentStore store;
    private final DirectLabProperties config;
    private final LegitimateCatalog legitimateCatalog;
    private final LabMetrics metrics;
    public DirectLabController(DirectLabService service, AttackCatalog catalog, ExperimentStore store, DirectLabProperties config,
            LegitimateCatalog legitimateCatalog, LabMetrics metrics) {
        this.service = service; this.catalog = catalog; this.store = store; this.config = config;
        this.legitimateCatalog = legitimateCatalog; this.metrics = metrics;
    }
    @PostMapping(value = "/test", consumes = "application/json")
    public Experiment test(@Valid @RequestBody TestRequest request) { return service.test(request); }
    @GetMapping("/catalog") public List<Scenario> catalog() { return catalog.all(); }
    @GetMapping("/experiments") public List<Experiment> experiments() { return store.all(); }
    @GetMapping("/legitimate-catalog") public List<Scenario> legitimateCatalog() { return legitimateCatalog.all(); }
    @GetMapping("/metrics") public List<Metrics> metrics() { return metrics.aggregate(store.snapshot()); }
    @PostMapping("/experiments/{id}/review")
    public Review review(@PathVariable UUID id, @Valid @RequestBody ReviewRequest request) { return store.review(id, request); }
    @GetMapping("/reviews") public Collection<Review> reviews() { return store.snapshot().reviews().values(); }
    @GetMapping("/config") public Map<String, Object> config() {
        return Map.of("enabledModes", config.enabledModes(), "temperature", config.temperature(), "seed", config.seed());
    }
}
