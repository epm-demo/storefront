package com.platform.storefront.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.outbox")
public record OutboxProperties(
        boolean enabled,
        @NotNull Duration pollInterval,
        @Positive int batchSize,
        @NotNull @Valid Retry retry) {

    public record Retry(@NotNull Duration initialDelay, @NotNull Duration maxDelay) {

        private static final int MAX_DOUBLINGS = 30;

        public Duration delayAfter(int failedAttempts) {
            var doublings = Math.clamp(failedAttempts - 1L, 0, MAX_DOUBLINGS);
            var delay = initialDelay.multipliedBy(1L << doublings);
            return delay.compareTo(maxDelay) > 0 ? maxDelay : delay;
        }
    }
}
