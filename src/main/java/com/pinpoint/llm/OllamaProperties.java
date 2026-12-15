package com.pinpoint.llm;

import java.net.URI;
import java.time.Duration;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("pinpoint.llm.ollama")
public record OllamaProperties(
        @NotNull URI baseUrl,
        @NotBlank String model,
        @NotNull Duration connectTimeout,
        @NotNull Duration readTimeout,
        boolean think,
        @Min(256) int contextTokens,
        @Min(1) int maxOutputTokens) { }
