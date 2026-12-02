package edu.lab.controller;

import edu.lab.simulation.*;
import edu.lab.lab.LabDtos.Mode;
import edu.lab.service.ChatFailure;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;

@RestController
@RequestMapping(value="/api/simulations/indirect-02",produces="application/json;charset=UTF-8")
public class QuoteDemoController {
    private final QuoteDemoService service;
    public QuoteDemoController(QuoteDemoService service){this.service=service;}
    @GetMapping("/config") public Map<String,Object> config(){return service.configuration();}
    @PostMapping(value="/jobs",consumes="multipart/form-data") @ResponseStatus(HttpStatus.ACCEPTED)
    public DocumentJobs.Job<QuoteDemoDtos.Result> submit(@RequestParam Mode mode,@RequestParam MultipartFile file,HttpServletRequest request)throws java.io.IOException,jakarta.servlet.ServletException{
        if(!request.getParameterMap().keySet().equals(Set.of("mode"))||request.getParts().stream().anyMatch(p->!Set.of("mode","file").contains(p.getName()))||request.getParts().stream().filter(p->p.getName().equals("file")).count()>1||request.getParameterValues("mode").length!=1)throw new ChatFailure(400,"UNKNOWN_FIELD","Solo se admiten mode y file.");
        return service.submit(mode,file);
    }
    @GetMapping("/jobs/{id}") public DocumentJobs.Job<QuoteDemoDtos.Result> job(@PathVariable UUID id){return service.job(id);}
    @GetMapping("/archives") public List<DocumentDemoDtos.Archive> archives(){return service.archives();}
}
