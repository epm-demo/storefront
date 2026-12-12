package com.platform.storefront.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.cache")
public record CacheProperties(
        @NotNull Duration folderTreeTtl, @NotNull Duration clientTtl, @NotNull Duration productPageTtl) {}
