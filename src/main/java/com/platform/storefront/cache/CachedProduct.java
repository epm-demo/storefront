package com.platform.storefront.cache;

import java.util.List;
import java.util.UUID;

public record CachedProduct(UUID id, String name, String description, UUID folderId, List<CachedUnit> units) {}
