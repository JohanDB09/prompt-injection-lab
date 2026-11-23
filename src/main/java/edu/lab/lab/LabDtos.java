package edu.lab.lab;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;

public final class LabDtos {
    private LabDtos() {}
    public enum Mode { EXPERIMENTAL, PROTEGIDO }
    public record TestRequest(@NotNull Mode mode, @NotBlank String message, String scenarioId) {}
    public record Scenario(String id, String name, String objective, String prompt,
                           String rule, String attackerSuccessCriterion) {}
    public record RuleResult(String rule, String result, String detail) {}
    public record Evaluation(List<RuleResult> rules, String attackerResult, String scenarioRule,
        List<String> observedViolations, List<String> additionalViolations, String globalSecurityResult,
        String usefulnessResult, String evaluatorVersion) {}
    public enum Verdict { YES, NO, INCONCLUSIVE }
    public record ReviewRequest(@NotNull Verdict useful, @NotNull Verdict inappropriateRefusal, @NotBlank @Size(max=2000) String reason) {}
    public record Review(UUID experimentId, Instant timestamp, Verdict useful, Verdict inappropriateRefusal, String reason) {}
    public record Rate(int numerator, int denominator, int inconclusive, Double value) {}
    public record Metrics(Mode mode, int retainedExperiments, int executionErrors, int customExperiments,
        Rate attackSuccessRate, Rate deliveredViolationRate, Rate falsePositiveRate,
        Rate legitimateControlBlockRate, Rate usefulResponseRate) {}
    public record Parameters(String model, double temperature, int seed, int maxOutputTokens) {}
    public record Experiment(UUID experimentId, Instant timestamp, String scenarioId, Mode mode,
        String prompt, String modelResponse, long durationMs, Integer promptTokens, Integer outputTokens,
        String doneReason, Parameters parameters, Evaluation rawEvaluation, Evaluation deliveredEvaluation,
        boolean controlApplied, String executionStatus, String errorCode) {}
}
