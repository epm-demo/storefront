package com.platform.storefront.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.platform.storefront.config.CacheProperties;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;

@Component
public class MissingFolderCache {

    private final Cache<UUID, Boolean> cache;

    public MissingFolderCache(CacheProperties properties, Ticker ticker) {
        this.cache = Caffeine.newBuilder()
                .maximumSize(properties.missingFolderMaxSize())
                .expireAfterWrite(properties.missingFolderTtl())
                .ticker(ticker)
                .build();
    }

    public boolean isMissing(UUID folderId, Predicate<UUID> existsInStore) {
        boolean missing = cache.get(folderId, id -> !existsInStore.test(id));
        if (!missing) {
            cache.invalidate(folderId);
        }
        return missing;
    }

    public void invalidate() {
        cache.invalidateAll();
    }
}
