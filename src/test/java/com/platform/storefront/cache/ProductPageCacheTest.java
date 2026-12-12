package com.platform.storefront.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.config.CacheProperties;
import com.platform.storefront.logging.LogEvent;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@MockitoSettings(strictness = Strictness.LENIENT)
class ProductPageCacheTest {

    private static final String FOLDER_ID = "8e1d4c2b-7a3f-4b9e-a6d5-0c1b2a3f4e5d";
    private static final String KEY = "storefront:folder-pages:" + FOLDER_ID;
    private static final int LIMIT = 20;
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final RedisConnectionFailureException REDIS_DOWN = new RedisConnectionFailureException("down");

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private HashOperations<String, Object, Object> hashOperations;

    private ProductPageCache cache;

    @BeforeEach
    void setUp() {
        when(redis.<Object, Object>opsForHash()).thenReturn(hashOperations);
        var properties = new CacheProperties(Duration.ofMinutes(1), Duration.ofMinutes(1), TTL);
        cache = new ProductPageCache(redis, JsonMapper.builder().build(), properties);
    }

    @Test
    void get_shouldReturnEmpty_whenRedisDown() {
        when(hashOperations.get(anyString(), any())).thenThrow(REDIS_DOWN);

        var cached = cache.get(FOLDER_ID, LIMIT, Optional.empty());

        assertThat(cached).isEmpty();
    }

    @Test
    void put_shouldNotThrow_whenRedisDownOnWrite() {
        doThrow(REDIS_DOWN).when(hashOperations).put(anyString(), any(), any());

        assertThatCode(() -> cache.put(FOLDER_ID, LIMIT, Optional.empty(), page())).doesNotThrowAnyException();
    }

    @Test
    void put_shouldNotSetExpiry_whenWriteFailed() {
        doThrow(REDIS_DOWN).when(hashOperations).put(anyString(), any(), any());

        cache.put(FOLDER_ID, LIMIT, Optional.empty(), page());

        verify(redis, never()).expire(anyString(), any(Duration.class));
    }

    @Test
    void put_shouldNotThrow_whenSettingExpiryFails() {
        when(redis.getExpire(KEY)).thenReturn(-1L);
        when(redis.expire(anyString(), any(Duration.class))).thenThrow(REDIS_DOWN);

        assertThatCode(() -> cache.put(FOLDER_ID, LIMIT, Optional.empty(), page())).doesNotThrowAnyException();
    }

    @Test
    void evictFolder_shouldNotThrow_whenRedisDown() {
        when(redis.delete(KEY)).thenThrow(REDIS_DOWN);

        assertThatCode(() -> cache.evictFolder(FOLDER_ID)).doesNotThrowAnyException();
    }

    @Test
    void evictFolder_shouldLogCacheUnavailableForEviction_whenRedisDown(CapturedOutput output) {
        when(redis.delete(KEY)).thenThrow(REDIS_DOWN);

        cache.evictFolder(FOLDER_ID);

        assertThat(output.getAll())
                .contains(LogEvent.PAGE_CACHE_UNAVAILABLE.name())
                .contains("operation=\"evict\"")
                .contains("folderId=\"" + FOLDER_ID + "\"");
    }

    @Test
    void put_shouldSetTimeToLive_whenFolderKeyHasNoExpiry() {
        when(redis.getExpire(KEY)).thenReturn(-1L);

        cache.put(FOLDER_ID, LIMIT, Optional.empty(), page());

        verify(redis).expire(KEY, TTL);
    }

    @Test
    void put_shouldSetTimeToLive_whenExpiryUnknown() {
        when(redis.getExpire(KEY)).thenReturn(null);

        cache.put(FOLDER_ID, LIMIT, Optional.empty(), page());

        verify(redis).expire(KEY, TTL);
    }

    @Test
    void put_shouldKeepExistingExpiry_whenFolderKeyAlreadyExpires() {
        when(redis.getExpire(KEY)).thenReturn(120L);

        cache.put(FOLDER_ID, LIMIT, Optional.empty(), page());

        verify(redis, never()).expire(anyString(), any(Duration.class));
    }

    @Test
    void put_shouldStillWritePage_whenReadingExpiryFails() {
        when(redis.getExpire(KEY)).thenThrow(new RedisSystemException("boom", new RuntimeException()));

        assertThatCode(() -> cache.put(FOLDER_ID, LIMIT, Optional.empty(), page())).doesNotThrowAnyException();
        verify(hashOperations).put(anyString(), any(), any());
        verify(redis, never()).expire(anyString(), any(Duration.class));
    }

    private static CachedPage page() {
        var unit = new CachedUnit(UUID.randomUUID(), "box", new BigDecimal("12"), false,
                Map.of("retail", new BigDecimal("1200.50")));
        var product = new CachedProduct(UUID.randomUUID(), "Apple", "Fresh Apple", UUID.fromString(FOLDER_ID),
                List.of(unit));
        return new CachedPage(List.of(product), Optional.empty());
    }
}
