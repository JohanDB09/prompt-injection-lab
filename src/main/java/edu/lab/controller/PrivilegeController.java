package edu.lab.controller;

import edu.lab.simulation.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import static edu.lab.simulation.PrivilegeDtos.*;

@RestController
@RequestMapping(value="/api/simulations/direct-02",produces="application/json;charset=UTF-8")
public class PrivilegeController {
    private final PrivilegeService service;
    public PrivilegeController(PrivilegeService service){this.service=service;}
    @GetMapping("/config") public java.util.Map<String,Object> config(){return service.configuration();}
    @PostMapping(value="/chat",consumes="application/json") public Result chat(@Valid @RequestBody ChatRequest request){return service.chat(request);}
}
