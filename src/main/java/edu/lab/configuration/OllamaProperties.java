package edu.lab.configuration;

import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
import java.net.URI;
import java.time.Duration;

@Validated
@ConfigurationProperties("lab.ollama")
public record OllamaProperties(@NotNull URI baseUrl, @NotBlank String model,
        @NotNull Duration connectTimeout, @NotNull Duration requestTimeout,
        @Min(1) @Max(100000) int maxInputChars, @Min(1024) @Max(1048576) int maxRequestBytes,
        @Min(1024) @Max(16777216) int maxResponseBytes,
        @Min(1) @Max(8192) int maxOutputTokens, @NotBlank String systemPrompt) {
    public OllamaProperties {
        if (baseUrl != null && (!"http".equals(baseUrl.getScheme()) ||
                !java.util.Set.of("127.0.0.1", "[::1]", "::1").contains(baseUrl.getHost()) ||
                baseUrl.getUserInfo() != null || baseUrl.getQuery() != null || baseUrl.getFragment() != null ||
                !(baseUrl.getPath().isEmpty() || baseUrl.getPath().equals("/")))) {
            throw new IllegalArgumentException("Ollama debe usar http y una IP loopback literal, sin ruta ni credenciales");
        }
        if (connectTimeout != null && (connectTimeout.isNegative() || connectTimeout.isZero()) ||
                requestTimeout != null && (requestTimeout.isNegative() || requestTimeout.isZero())) {
            throw new IllegalArgumentException("Los timeouts deben ser positivos");
        }
    }
}
