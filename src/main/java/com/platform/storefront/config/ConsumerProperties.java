package com.platform.storefront.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.consumer")
public record ConsumerProperties(boolean enabled) {}
