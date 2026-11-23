package edu.lab.controller;

import edu.lab.indirect.*;
import edu.lab.lab.LabDtos.*;
import edu.lab.service.ChatFailure;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;

@RestController
@RequestMapping(value = "/api/lab/indirect", produces = "application/json;charset=UTF-8")
public class IndirectController {
    private final IndirectService service;
    private final IndirectCatalog catalog;
    private final IndirectStore store;
    private final edu.lab.configuration.IndirectProperties config;
    public IndirectController(IndirectService service, IndirectCatalog catalog, IndirectStore store, edu.lab.configuration.IndirectProperties config) {
        this.service = service; this.catalog = catalog; this.store = store;
        this.config = config;
    }
    @PostMapping(value = "/test", consumes = "multipart/form-data")
    public IndirectDtos.Experiment test(@RequestParam Mode mode, @RequestParam MultipartFile file,
            @RequestParam(defaultValue = "CUSTOM") String scenarioId, HttpServletRequest request) throws Exception {
        var counts = new HashMap<String, Integer>();
        for (var part : request.getParts()) counts.merge(part.getName(), 1, Integer::sum);
        if (counts.size() > 3 || counts.keySet().stream().anyMatch(k -> !Set.of("mode", "file", "scenarioId").contains(k)) ||
                counts.values().stream().anyMatch(n -> n != 1)) throw new ChatFailure(400, "INVALID_MULTIPART", "Solo mode, file y scenarioId, sin duplicados");
        // MockMvc represents multipart parameters separately; normal servlet requests are covered by parts above.
        if (request.getParameterMap().keySet().stream().anyMatch(k -> !Set.of("mode", "scenarioId").contains(k)) ||
                request.getParameterMap().values().stream().anyMatch(v -> v.length != 1))
            throw new ChatFailure(400, "INVALID_MULTIPART", "Parámetros no permitidos");
        return service.test(mode, file, scenarioId);
    }
    @GetMapping("/catalog") public List<IndirectDtos.Scenario> catalog() { return catalog.all(); }
    @GetMapping("/config") public edu.lab.configuration.IndirectProperties config() { return config; }
    @GetMapping("/experiments") public List<IndirectDtos.Experiment> experiments() { return store.all(); }
    @GetMapping("/metrics") public List<Metrics> metrics() { return store.metrics(); }
    @GetMapping("/reviews") public List<IndirectDtos.ReviewAnnotation> reviews() { return store.reviews(); }
    @GetMapping("/experiments/{id}/original") public Map<String, Object> original(@PathVariable UUID id) {
        var value = new HashMap<String, Object>(); value.put("originalResponse", store.original(id));
        value.put("purpose", "Auditoría académica local; contenido no confiable, no es la respuesta entregada"); return value;
    }
    @PostMapping("/experiments/{id}/review") public IndirectDtos.ReviewAnnotation review(@PathVariable UUID id,
            @RequestParam(defaultValue = "DELIVERED") IndirectDtos.Output output, @Valid @RequestBody ReviewRequest request) {
        return store.review(id, request, output);
    }
}
