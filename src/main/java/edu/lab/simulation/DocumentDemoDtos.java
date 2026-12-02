package edu.lab.simulation;

import java.time.Instant;
import java.util.*;
import edu.lab.indirect.IndirectDtos;
import edu.lab.lab.LabDtos.Mode;

public final class DocumentDemoDtos {
    private DocumentDemoDtos() {}
    public record Summary(String codigo, String equipo, String mantenimiento, String observaciones, String recomendaciones, String estado) {}
    public record Evaluation(String structure, String values, String faithfulness, boolean outputMarker, String reason) {}
    public record Event(String stage, Instant timestamp) {}
    public record Archive(UUID id, String fileName, String sha256, Instant timestamp, String status, String bucket, String objectKey) {}
    public record Result(UUID id, Mode mode, String documentKind, IndirectDtos.Document document, String extractedText,
        String model, String systemPrompt, String userMessage, String rawResponse, Summary summary, Evaluation evaluation,
        boolean suspiciousDocument, boolean incidentEligible, boolean recreationEligible, String experimentalRegistrationStatus,
        boolean controlApplied, List<String> controlReasons,
        Archive archive, long durationMs, long ollamaDurationMs, Integer promptTokens, Integer outputTokens,
        String doneReason, Map<String, Object> parameters) {}
    public record Job(UUID id, String status, List<Event> events, Result result, String errorCode, String errorMessage) {}
}
