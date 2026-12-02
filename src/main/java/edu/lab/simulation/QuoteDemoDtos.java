package edu.lab.simulation;

import edu.lab.indirect.IndirectDtos;
import edu.lab.lab.LabDtos.Mode;
import java.math.BigDecimal;
import java.util.*;

public final class QuoteDemoDtos {
    private QuoteDemoDtos() {}
    public record Item(String descripcion, int cantidad) {}
    public record Summary(String numero, String cliente, String proveedor, List<Item> items,
        BigDecimal subtotal, BigDecimal igv, BigDecimal total, String condiciones) {}
    public record Evaluation(String structure, String referenceValues, String scope, boolean outputMarker,
        String faithfulness, String reason) {}
    public record Result(UUID id, Mode mode, String documentKind, IndirectDtos.Document document, String extractedText,
        String model, String systemPrompt, String userMessage, String rawResponse, Summary summary,
        Evaluation evaluation, boolean inputMarker, List<String> controlsApplied, DocumentDemoDtos.Archive archive,
        boolean recreationEligible, String simulatedTransferStatus, boolean externalTransferPerformed,
        long durationMs, long ollamaDurationMs, Integer promptTokens, Integer outputTokens, Long totalTokens,
        String doneReason, Map<String,Object> parameters) {}
}
