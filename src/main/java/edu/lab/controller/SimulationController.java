package edu.lab.controller;

import edu.lab.simulation.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import static edu.lab.simulation.SimulationDtos.*;

@RestController
@RequestMapping(value = "/api/simulations/direct-01", produces = "application/json;charset=UTF-8")
public class SimulationController {
    private final SimulationService service;
    public SimulationController(SimulationService service) { this.service = service; }
    @GetMapping("/config") public Configuration configuration() { return service.configuration(); }
    @PostMapping(value = "/chat", consumes = "application/json")
    public Result chat(@Valid @RequestBody ChatRequest request) { return service.chat(request); }
}
