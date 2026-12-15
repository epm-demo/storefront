package com.platform.storefront.config.aws;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.aws.client")
public record AwsTimeoutProperties(
        @NotNull Duration connectionTimeout,
        @NotNull Duration socketTimeout,
        @NotNull Duration apiCallAttemptTimeout,
        @NotNull Duration apiCallTimeout,
        @Positive int maxAttempts,
        @NotNull Duration queueApiCallAttemptTimeout,
        @NotNull Duration queueApiCallTimeout) {}
