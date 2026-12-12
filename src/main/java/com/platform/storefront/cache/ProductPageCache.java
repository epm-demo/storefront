package com.platform.storefront.cache;

import com.platform.storefront.config.CacheProperties;
import com.platform.storefront.logging.LogEvent;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class ProductPageCache {

    private static final Logger LOG = LoggerFactory.getLogger(ProductPageCache.class);
    private static final String KEY_PREFIX = "storefront:folder-pages:";
    private static final String FIRST_PAGE_CURSOR = "first";

    private final StringRedisTemplate redis;
    private final JsonMapper jsonMapper;
    private final CacheProperties properties;

    public Optional<CachedPage> get(String folderId, int limit, Optional<String> cursor) {
        try {
            Object json = redis.opsForHash().get(key(folderId), field(limit, cursor));
            return Optional.ofNullable(json).map(value -> jsonMapper.readValue(value.toString(), CachedPage.class));
        } catch (DataAccessException | JacksonException e) {
            logUnavailable("read", folderId, e);
            return Optional.empty();
        }
    }

    public void put(String folderId, int limit, Optional<String> cursor, CachedPage page) {
        try {
            String key = key(folderId);
            redis.opsForHash().put(key, field(limit, cursor), jsonMapper.writeValueAsString(page));
            if (hasNoExpiry(key)) {
                redis.expire(key, properties.productPageTtl());
            }
        } catch (DataAccessException | JacksonException e) {
            logUnavailable("write", folderId, e);
        }
    }

    public void evictFolder(String folderId) {
        try {
            redis.delete(key(folderId));
        } catch (DataAccessException e) {
            logUnavailable("evict", folderId, e);
        }
    }

    private boolean hasNoExpiry(String key) {
        Long secondsToLive = redis.getExpire(key);
        return secondsToLive == null || secondsToLive < 0;
    }

    private String key(String folderId) {
        return KEY_PREFIX + folderId;
    }

    private String field(int limit, Optional<String> cursor) {
        return limit + ":" + cursor.orElse(FIRST_PAGE_CURSOR);
    }

    private void logUnavailable(String operation, String folderId, Exception cause) {
        LOG.atWarn()
                .addKeyValue("event", LogEvent.PAGE_CACHE_UNAVAILABLE)
                .addKeyValue("operation", operation)
                .addKeyValue("folderId", folderId)
                .setCause(cause)
                .log("Product page cache unavailable");
    }
}
