package com.platform.storefront.config.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.ai")
public record AiProperties(
        @NotBlank String model,
        @NotNull Thinking thinking,
        @NotBlank String effort,
        @Positive long maxTokens,
        @NotNull Duration timeout,
        @Positive int maxAttempts,
        @NotNull Duration retryWait,
        @NotNull @Valid CircuitBreaker circuitBreaker,
        @NotNull @Valid Bulkhead bulkhead,
        @NotNull @Valid Prompt prompt) {

    public enum Thinking {
        OFF,
        ADAPTIVE
    }

    public record CircuitBreaker(
            @Positive int slidingWindowSize,
            @Positive int minimumNumberOfCalls,
            @Positive int failureRateThreshold,
            @NotNull Duration waitInOpenState,
            @Positive int halfOpenCalls) {}

    public record Bulkhead(@Positive int maxConcurrentCalls, @NotNull Duration maxWait) {}

    public record Prompt(
            @NotBlank String system,
            @NotBlank String userTemplate,
            @NotEmpty List<@Valid Example> examples) {}

    public record Example(@NotBlank String input, @NotBlank String output) {}
}
