package com.platform.storefront.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.cache")
public record CacheProperties(
        @NotNull Duration folderTreeTtl,
        @NotNull Duration clientTtl,
        @NotNull Duration productPageTtl,
        @DecimalMin("0.0") @DecimalMax("0.5") @DefaultValue("0.1") double productPageTtlJitter,
        @NotNull @DefaultValue("5s") Duration missingFolderTtl,
        @Positive @DefaultValue("10000") long missingFolderMaxSize) {}
