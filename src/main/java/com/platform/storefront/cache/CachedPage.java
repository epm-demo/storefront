package com.platform.storefront.cache;

import java.util.List;
import java.util.Optional;

public record CachedPage(List<CachedProduct> items, Optional<String> nextCursor) {}
