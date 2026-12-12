package com.platform.storefront.service.payload;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public record OrderAcceptedPayload(
        @NotNull UUID orderId,
        @NotBlank String sourceOrderId,
        @NotNull UUID clientId,
        @NotEmpty List<@NotNull @Valid Line> lines) {

    public static final String EVENT_TYPE = "OrderAccepted";

    public record Line(
            @NotNull UUID productId,
            @NotBlank String unitName,
            @NotBlank String coefficient,
            @NotBlank String quantity,
            @NotBlank String unitPrice) {}
}
