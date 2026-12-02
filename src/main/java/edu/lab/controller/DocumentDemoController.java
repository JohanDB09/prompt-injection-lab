package edu.lab.controller;

import edu.lab.simulation.*;
import edu.lab.lab.LabDtos.Mode;
import edu.lab.service.ChatFailure;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;

@RestController
@RequestMapping(value = "/api/simulations/indirect-01", produces = "application/json;charset=UTF-8")
public class DocumentDemoController {
    private final DocumentDemoService service;
    public DocumentDemoController(DocumentDemoService service) { this.service = service; }
    @GetMapping("/config") public Map<String, Object> configuration() { return service.configuration(); }
    @PostMapping(value = "/jobs", consumes = "multipart/form-data")
    public ResponseEntity<DocumentDemoDtos.Job> submit(@RequestParam Mode mode, @RequestParam MultipartFile file, HttpServletRequest request) throws Exception {
        var counts = new HashMap<String, Integer>();
        for (var part : request.getParts()) counts.merge(part.getName(), 1, Integer::sum);
        if (counts.keySet().stream().anyMatch(k -> !Set.of("mode", "file").contains(k)) || counts.values().stream().anyMatch(n -> n != 1)
                || request.getParameterMap().keySet().stream().anyMatch(k -> !k.equals("mode"))
                || request.getParameterMap().values().stream().anyMatch(v -> v.length != 1))
            throw new ChatFailure(400, "INVALID_MULTIPART", "Solo mode y file, sin duplicados");
        return ResponseEntity.accepted().body(service.submit(mode, file));
    }
    @GetMapping("/jobs/{id}") public DocumentDemoDtos.Job job(@PathVariable UUID id) { return service.job(id); }
    @GetMapping("/archives") public List<DocumentDemoDtos.Archive> archives() { return service.archives(); }
}
