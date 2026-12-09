package com.platform.storefront.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.outbox")
public record OutboxProperties(boolean enabled, @NotNull Duration pollInterval, @Positive int batchSize) {}
