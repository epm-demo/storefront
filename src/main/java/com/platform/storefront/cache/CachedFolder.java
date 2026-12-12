package com.platform.storefront.cache;

import java.util.List;
import java.util.UUID;

public record CachedFolder(UUID id, String name, List<CachedFolder> children) {}
