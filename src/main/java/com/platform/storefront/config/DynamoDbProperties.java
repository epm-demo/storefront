package com.platform.storefront.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("storefront.dynamodb")
public record DynamoDbProperties(@NotNull @Valid Tables tables) {

    public record Tables(
            @NotBlank String folders,
            @NotBlank String products,
            @NotBlank String clients,
            @NotBlank String orders,
            @NotBlank String outbox) {}
}
