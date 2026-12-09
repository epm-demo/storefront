package com.platform.storefront.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.cognito")
public record CognitoProperties(@NotBlank String userPoolId) {}
