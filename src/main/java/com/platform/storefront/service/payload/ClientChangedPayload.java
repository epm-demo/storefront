package com.platform.storefront.service.payload;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ClientChangedPayload(
        @NotNull UUID clientId,
        @NotBlank String name,
        @NotBlank @Email String email,
        @NotNull UUID priceTypeId) {

    public static final String EVENT_TYPE = "ClientChanged";
}
