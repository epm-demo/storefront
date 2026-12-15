package com.platform.storefront.cache;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.support.IntegrationTest;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ProductPageCacheIT extends IntegrationTest {

    private static final String FOLDER_ID = "8e1d4c2b-7a3f-4b9e-a6d5-0c1b2a3f4e5d";
    private static final String OTHER_FOLDER_ID = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d";
    private static final int LIMIT = 20;
    private static final Optional<String> NEXT_CURSOR = Optional.of("eyJwcm9kdWN0SWQiOiJ4In0");

    @Autowired
    private ProductPageCache cache;

    @Test
    void get_shouldReturnStoredPage_whenPagePut() {
        var page = page("Apple", NEXT_CURSOR);
        cache.put(FOLDER_ID, LIMIT, Optional.empty(), page);

        var cached = cache.lookup(FOLDER_ID, LIMIT, Optional.empty());

        assertThat(cached).isEqualTo(new PageLookup.Hit(page));
    }

    @Test
    void get_shouldReturnEmpty_whenPageNotPut() {
        var cached = cache.lookup(FOLDER_ID, LIMIT, Optional.empty());

        assertThat(cached).isInstanceOf(PageLookup.Miss.class);
    }

    @Test
    void get_shouldReturnEmpty_whenOnlyOtherLimitPut() {
        cache.put(FOLDER_ID, LIMIT, Optional.empty(), page("Apple", NEXT_CURSOR));

        var cached = cache.lookup(FOLDER_ID, LIMIT + 1, Optional.empty());

        assertThat(cached).isInstanceOf(PageLookup.Miss.class);
    }

    @Test
    void put_shouldExpireFolderKey_whenPageStored() {
        cache.put(FOLDER_ID, LIMIT, Optional.empty(), page("Apple", NEXT_CURSOR));

        var ttl = redis.getExpire("storefront:folder-pages:" + FOLDER_ID);

        assertThat(ttl).isPositive();
    }

    @Test
    void put_shouldNotExtendExpiry_whenSecondPageStoredInSameFolder() {
        var key = "storefront:folder-pages:" + FOLDER_ID;
        cache.put(FOLDER_ID, LIMIT, Optional.empty(), page("Apple", NEXT_CURSOR));
        redis.expire(key, Duration.ofSeconds(30));

        cache.put(FOLDER_ID, LIMIT, NEXT_CURSOR, page("Banana", Optional.empty()));

        assertThat(redis.getExpire(key)).isPositive().isLessThanOrEqualTo(30);
    }

    @Test
    void evictFolder_shouldRemoveEveryPageOfFolder_whenCalled() {
        cache.put(FOLDER_ID, LIMIT, Optional.empty(), page("Apple", NEXT_CURSOR));
        cache.put(FOLDER_ID, LIMIT, NEXT_CURSOR, page("Banana", Optional.empty()));

        cache.evictFolder(FOLDER_ID);

        assertThat(
                List.of(cache.lookup(FOLDER_ID, LIMIT, Optional.empty()), cache.lookup(FOLDER_ID, LIMIT, NEXT_CURSOR)))
                .allMatch(PageLookup.Miss.class::isInstance);
    }

    @Test
    void evictFolder_shouldKeepPagesOfOtherFolders_whenCalled() {
        var otherPage = page("Cherry", Optional.empty());
        cache.put(OTHER_FOLDER_ID, LIMIT, Optional.empty(), otherPage);

        cache.evictFolder(FOLDER_ID);

        assertThat(cache.lookup(OTHER_FOLDER_ID, LIMIT, Optional.empty())).isEqualTo(new PageLookup.Hit(otherPage));
    }

    private static CachedPage page(String productName, Optional<String> nextCursor) {
        var unit = new CachedUnit(UUID.randomUUID(), "box", new BigDecimal("12"), false,
                Map.of("retail", new BigDecimal("1200.50")));
        var product = new CachedProduct(UUID.randomUUID(), productName, "Fresh " + productName,
                UUID.fromString(FOLDER_ID), List.of(unit));
        return new CachedPage(List.of(product), nextCursor);
    }
}
