package com.platform.storefront.service.payload;

import java.util.List;
import java.util.UUID;

public record OrderPlacedPayload(String sourceOrderId, UUID clientId, List<Line> lines) {

    public static final String EVENT_TYPE = "OrderPlaced";

    public record Line(UUID productId, String unitName, String coefficient, String quantity, String unitPrice) {}
}
