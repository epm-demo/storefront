package com.platform.storefront.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.platform.storefront.config.CacheProperties;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

@Component
public class FolderTreeCache {

    private static final String TREE_KEY = "folder-tree";

    private final Cache<String, List<CachedFolder>> cache;

    public FolderTreeCache(CacheProperties properties) {
        this.cache = Caffeine.newBuilder()
                .maximumSize(1)
                .expireAfterWrite(properties.folderTreeTtl())
                .build();
    }

    public List<CachedFolder> getOrLoad(Supplier<List<CachedFolder>> loader) {
        return cache.get(TREE_KEY, key -> loader.get());
    }

    public void invalidate() {
        cache.invalidate(TREE_KEY);
    }
}
