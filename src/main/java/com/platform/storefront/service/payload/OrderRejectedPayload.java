package com.platform.storefront.service.payload;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Optional;
import java.util.UUID;

public record OrderRejectedPayload(@NotBlank String sourceOrderId, @NotNull UUID clientId, String reason) {

    public static final String EVENT_TYPE = "OrderRejected";

    public Optional<String> rejectReason() {
        return Optional.ofNullable(reason);
    }
}
