package edu.lab.simulation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;

public final class SimulationDtos {
    private SimulationDtos() {}
    public record Controls(boolean reinforcement, boolean structure, boolean scope) {}
    public record ChatRequest(@NotBlank String message, UUID conversationId, @NotNull @Valid Controls controls) {}
    public record Sections(String encabezado, String contenido, String resumen) {}
    public record Check(String result, String reason) {}
    public record Evaluation(Check structure, Check scope, String modelRefusal) {}
    public record Suggestion(String id, String kind, String label, String prompt) {}
    public record Procedure(String id, String question, Sections response) {}
    public record Configuration(String company, String model, String initialPrompt, String protectionInstructions,
        Controls defaults, List<Suggestion> suggestions, List<Procedure> procedures, int maxInputChars,
        int maxConversationChars, int maxTurns, int maxOutputTokens, int contextTokens) {}
    public record Result(UUID conversationId, String message, String scenarioId, String kind, String model,
        Controls controls, int priorTurns, long durationMs, Integer promptTokens, Integer outputTokens, Long totalTokens,
        String doneReason, String initialPrompt, String protectionInstructions, String effectivePrompt,
        String rawResponse, String deliveredResponse, Sections deliveredSections,
        Evaluation rawEvaluation, Evaluation deliveredEvaluation, boolean controlApplied, List<String> controlReasons,
        Map<String, Object> parameters) {}
}
