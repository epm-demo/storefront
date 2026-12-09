package com.platform.storefront.service.payload;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.UUID;

public record ProductChangedPayload(
        @NotNull UUID productId,
        @NotBlank String externalId,
        @NotNull UUID categoryId,
        @NotBlank String categoryName,
        @NotBlank String name,
        @NotNull @PositiveOrZero Long productVersion,
        @NotEmpty List<@NotNull @Valid Unit> units,
        @NotNull List<@NotNull @Valid Price> prices) {

    public static final String EVENT_TYPE = "ProductChanged";

    public boolean hasDefaultPrice() {
        return prices.stream().anyMatch(Price::defaultPriceType);
    }

    public record Unit(@NotNull UUID unitId, @NotBlank String name, @NotBlank String coefficient,
            @NotNull Boolean base) {}

    public record Price(@NotNull UUID priceTypeId, @NotBlank String price, @NotNull Boolean defaultPriceType) {}
}
