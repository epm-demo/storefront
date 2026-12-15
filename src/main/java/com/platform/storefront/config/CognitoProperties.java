package com.platform.storefront.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.cognito")
public record CognitoProperties(
        @NotBlank @Pattern(regexp = "[^${}]*", message = "must not contain an unresolved placeholder") String userPoolId) {}
