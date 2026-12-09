package com.platform.storefront.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.security")
public record SecurityProperties(@NotBlank String issuerUri, @NotBlank String jwkSetUri) {}
