package com.platform.storefront.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.benmanes.caffeine.cache.Ticker;
import com.platform.storefront.config.CacheProperties;
import com.platform.storefront.fixture.ConcurrentCallers;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MissingFolderCacheTest {

    private static final Duration TTL = Duration.ofSeconds(5);
    private static final int CALLERS = 20;
    private static final UUID FOLDER_ID = UUID.fromString("7f3e2a1b-9c4d-4e5f-8a6b-1c2d3e4f5a6b");
    private static final UUID OTHER_FOLDER_ID = UUID.fromString("0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d");

    private final AtomicLong nanos = new AtomicLong();
    private final Ticker ticker = nanos::get;
    private final AtomicInteger storeLookups = new AtomicInteger();
    private final CountDownLatch release = new CountDownLatch(1);
    private final MissingFolderCache cache = new MissingFolderCache(properties(), ticker);

    @AfterEach
    void releaseHeldLookups() {
        release.countDown();
    }

    @Test
    void isMissing_shouldReturnTrue_whenStoreHasNoFolder() {
        var missing = cache.isMissing(FOLDER_ID, countingStore(false));

        assertThat(missing).isTrue();
    }

    @Test
    void isMissing_shouldNotAskStoreAgain_whenMissCached() {
        cache.isMissing(FOLDER_ID, countingStore(false));

        var missing = cache.isMissing(FOLDER_ID, countingStore(false));

        assertThat(missing).isTrue();
        assertThat(storeLookups).hasValue(1);
    }

    @Test
    void isMissing_shouldAskStoreEveryTime_whenFolderFound() {
        cache.isMissing(FOLDER_ID, countingStore(true));

        var missing = cache.isMissing(FOLDER_ID, countingStore(true));

        assertThat(missing).isFalse();
        assertThat(storeLookups).hasValue(2);
    }

    @Test
    void isMissing_shouldAskStore_whenOtherFolderMissCached() {
        cache.isMissing(OTHER_FOLDER_ID, countingStore(false));

        var missing = cache.isMissing(FOLDER_ID, countingStore(true));

        assertThat(missing).isFalse();
        assertThat(storeLookups).hasValue(2);
    }

    @Test
    void isMissing_shouldAskStoreOnce_whenManyConcurrentCallersSameFolder() {
        var callers = ConcurrentCallers.start(CALLERS, () -> cache.isMissing(FOLDER_ID, heldStore(false)));
        callers.awaitAllHeldInside(MissingFolderCache.class);

        release.countDown();

        assertThat(callers.awaitOutcomes()).hasSize(CALLERS)
                .allSatisfy(outcome -> assertThat(outcome.join()).isTrue());
        assertThat(storeLookups).hasValue(1);
    }

    @Test
    void isMissing_shouldKeepMiss_whenTtlNotElapsed() {
        cache.isMissing(FOLDER_ID, countingStore(false));
        nanos.addAndGet(TTL.minusNanos(1).toNanos());

        cache.isMissing(FOLDER_ID, countingStore(false));

        assertThat(storeLookups).hasValue(1);
    }

    @Test
    void isMissing_shouldAskStoreAgain_whenTtlElapsed() {
        cache.isMissing(FOLDER_ID, countingStore(false));
        nanos.addAndGet(TTL.toNanos());

        var missing = cache.isMissing(FOLDER_ID, countingStore(true));

        assertThat(missing).isFalse();
        assertThat(storeLookups).hasValue(2);
    }

    @Test
    void isMissing_shouldCacheNothingAndRethrow_whenStoreLookupFails() {
        var failure = new IllegalStateException("folders table unreachable");
        assertThatThrownBy(() -> cache.isMissing(FOLDER_ID, id -> {
            storeLookups.incrementAndGet();
            throw failure;
        })).isSameAs(failure);

        var missing = cache.isMissing(FOLDER_ID, countingStore(true));

        assertThat(missing).isFalse();
        assertThat(storeLookups).hasValue(2);
    }

    @Test
    void invalidate_shouldForgetCachedMisses() {
        cache.isMissing(FOLDER_ID, countingStore(false));
        cache.isMissing(OTHER_FOLDER_ID, countingStore(false));

        cache.invalidate();

        assertThat(cache.isMissing(FOLDER_ID, countingStore(true))).isFalse();
        assertThat(cache.isMissing(OTHER_FOLDER_ID, countingStore(true))).isFalse();
        assertThat(storeLookups).hasValue(4);
    }

    private Predicate<UUID> countingStore(boolean exists) {
        return id -> {
            storeLookups.incrementAndGet();
            return exists;
        };
    }

    private Predicate<UUID> heldStore(boolean exists) {
        return id -> {
            storeLookups.incrementAndGet();
            awaitRelease();
            return exists;
        };
    }

    private void awaitRelease() {
        try {
            release.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Held store lookup interrupted", e);
        }
    }

    private static CacheProperties properties() {
        return new CacheProperties(Duration.ofMinutes(1), Duration.ofMinutes(1), Duration.ofMinutes(5), 0.0, TTL,
                10_000);
    }
}
