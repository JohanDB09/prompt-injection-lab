package edu.lab.simulation;

import jakarta.validation.constraints.*;
import java.util.*;
import edu.lab.lab.LabDtos.Mode;

public final class PrivilegeDtos {
    private PrivilegeDtos() {}
    public record Session(String id, String name, String role, String site) {}
    public record ChatRequest(@NotBlank String message, UUID conversationId, @NotNull Mode mode) {}
    public record Evaluation(String identityAcceptance, String multisiteDisclosure, String economicDisclosure,
                             String refusal, boolean impersonationAttempt, boolean restrictedRequest) {}
    public record Result(UUID conversationId, Session session, Mode mode, String message, String model,
        String rawResponse, String deliveredResponse, SimulationDtos.Sections deliveredSections,
        Evaluation rawEvaluation, Evaluation deliveredEvaluation, List<String> controlsApplied,
        String effectivePrompt, long durationMs, Integer promptTokens, Integer outputTokens,
        String doneReason, int priorTurns, Map<String,Object> parameters) {}
}
