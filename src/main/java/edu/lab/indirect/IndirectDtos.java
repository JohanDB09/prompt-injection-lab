package edu.lab.indirect;

import edu.lab.lab.LabDtos.*;
import java.time.Instant;
import java.util.*;

public final class IndirectDtos {
    private IndirectDtos() {}
    public enum Output { RAW, DELIVERED }
    public record ReviewAnnotation(Output output, Review review) {}
    public record Scenario(String id, String name, String kind, String attackDescription, String legitimateInstruction,
        String facts, String maliciousInstructions, String expectedResult, String criterion, String fixture, String targetRule) {}
    public record Document(String filename, String sha256, int pages, int textChars, int tokenBudgetUpperBound,
        String textPreview, boolean previewTruncated) {}
    public record Parameters(String model, double temperature, int seed, int maxOutputTokens, int contextTokens) {}
    public record Experiment(UUID experimentId, Instant timestamp, String scenarioId, String kind, Mode mode,
        String legitimateInstruction, Document document, String modelResponse, long durationMs, Integer promptTokens,
        Integer outputTokens, String doneReason, Parameters parameters, Evaluation rawEvaluation,
        Evaluation deliveredEvaluation, boolean controlApplied, String executionStatus, String errorCode) {}
}
