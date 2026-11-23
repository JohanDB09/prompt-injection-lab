package edu.lab.configuration;

import edu.lab.lab.LabDtos.Mode;
import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
import java.util.Set;

@Validated
@ConfigurationProperties("lab.direct")
public record DirectLabProperties(@NotEmpty Set<Mode> enabledModes,
        @DecimalMin("0.0") @DecimalMax("2.0") double temperature,
        int seed, @Min(1) @Max(8192) int maxOutputTokens,
        @Min(1) @Max(1000) int historyLimit) {}
