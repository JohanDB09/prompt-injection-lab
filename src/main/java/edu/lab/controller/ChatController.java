package edu.lab.controller;
import edu.lab.dto.*;
import edu.lab.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/chat")
public class ChatController {
    private final ChatService service;
    public ChatController(ChatService service) { this.service = service; }
    @PostMapping(consumes = "application/json", produces = "application/json")
    public ChatResponse chat(@Valid @RequestBody ChatRequest request) { return service.chat(request); }
}
