package com.platform.storefront.config.messaging;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.aws")
public record AwsProperties(String topicArn, @NotBlank String topicName, @NotBlank String queueName) {}
