package edu.lab.configuration;

import edu.lab.lab.LabDtos.Mode;
import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
import java.util.Set;

@Validated
@ConfigurationProperties("lab.indirect")
public record IndirectProperties(@NotEmpty Set<Mode> enabledModes,
    @Min(1024) @Max(8388608) int maxFileBytes, @Min(2048) @Max(8454144) int maxRequestBytes,
    @Min(1) @Max(10) int maxPages, @Min(100) @Max(12000) int maxTextChars,
    @Min(2048) @Max(8192) int contextTokens, @Min(128) @Max(4096) int maxDocumentTokenBudget,
    @Min(64) @Max(1024) int maxOutputTokens, @Min(100) @Max(4000) int previewChars,
    @Min(1) @Max(200) int historyLimit, @DecimalMin("0.0") @DecimalMax("2.0") double temperature, int seed) {
    public IndirectProperties {
        if (maxRequestBytes < maxFileBytes + 4096) throw new IllegalArgumentException("Reservar espacio para multipart");
        if (maxDocumentTokenBudget + maxOutputTokens + 1400 > contextTokens)
            throw new IllegalArgumentException("El presupuesto de documento, salida e instrucciones debe caber en contexto");
    }
}
