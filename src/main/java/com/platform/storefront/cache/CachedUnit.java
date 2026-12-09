package com.platform.storefront.cache;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

public record CachedUnit(
        UUID unitId, String name, BigDecimal coefficient, boolean base, Map<String, BigDecimal> pricesByPriceType) {}
