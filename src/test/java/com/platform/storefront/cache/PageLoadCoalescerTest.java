package com.platform.storefront.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.storefront.fixture.ConcurrentCallers;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PageLoadCoalescerTest {

    private static final int CALLERS = 20;
    private static final String KEY = "folder-a:20:first";
    private static final String OTHER_KEY = "folder-b:20:first";
    private static final CachedPage PAGE = new CachedPage(List.of(), Optional.of("next"));
    private static final CachedPage OTHER_PAGE = new CachedPage(List.of(), Optional.empty());

    private final PageLoadCoalescer coalescer = new PageLoadCoalescer();
    private final CountDownLatch release = new CountDownLatch(1);
    private final AtomicInteger loaderCalls = new AtomicInteger();

    @AfterEach
    void releaseHeldLoaders() {
        release.countDown();
    }

    @Test
    void load_shouldCallLoaderOnce_whenManyConcurrentCallersSameKey() {
        var callers = ConcurrentCallers.start(CALLERS, () -> coalescer.load(KEY, heldLoader(() -> PAGE)));
        callers.awaitAllParkedInside(PageLoadCoalescer.class);

        release.countDown();
        callers.awaitOutcomes();

        assertThat(loaderCalls).hasValue(1);
    }

    @Test
    void load_shouldReturnLoadedPageToEveryCaller_whenManyConcurrentCallersSameKey() {
        var callers = ConcurrentCallers.start(CALLERS, () -> coalescer.load(KEY, heldLoader(() -> PAGE)));
        callers.awaitAllParkedInside(PageLoadCoalescer.class);

        release.countDown();

        assertThat(callers.awaitOutcomes()).hasSize(CALLERS)
                .allSatisfy(outcome -> assertThat(outcome.join())
                        .isSameAs(PAGE));
    }

    @Test
    void load_shouldRethrowOriginalException_whenLoaderFails() {
        var failure = new UncheckedIOException(new IOException("products table unreachable"));
        var callers = ConcurrentCallers.start(CALLERS, () -> coalescer.load(KEY, heldLoader(() -> {
            throw failure;
        })));
        callers.awaitAllParkedInside(PageLoadCoalescer.class);

        release.countDown();

        assertThat(callers.awaitOutcomes()).hasSize(CALLERS)
                .allSatisfy(outcome -> assertThat(outcome
                        .exceptionNow()).isInstanceOf(UncheckedIOException.class)
                        .hasMessageContaining(
                                "products table unreachable"));
    }

    @Test
    void load_shouldCallLoaderAgain_whenPreviousLoadFailed() {
        assertThatThrownBy(() -> coalescer.load(KEY, countingLoader(() -> {
            throw new IllegalStateException("first load fails");
        }))).isInstanceOf(IllegalStateException.class);

        var page = coalescer.load(KEY, countingLoader(() -> PAGE));

        assertThat(page).isSameAs(PAGE);
        assertThat(loaderCalls).hasValue(2);
    }

    @Test
    void load_shouldCallLoaderAgain_whenPreviousLoadSucceeded() {
        coalescer.load(KEY, countingLoader(() -> PAGE));

        coalescer.load(KEY, countingLoader(() -> PAGE));

        assertThat(loaderCalls).hasValue(2);
    }

    @Test
    void load_shouldLoadSeparately_whenKeysDiffer() {
        startHeldLeader(() -> PAGE);

        var other = ConcurrentCallers.start(1, () -> coalescer.load(OTHER_KEY, countingLoader(() -> OTHER_PAGE)));

        assertThat(other.awaitOutcomes()).singleElement()
                .satisfies(outcome -> assertThat(outcome.join())
                        .isSameAs(OTHER_PAGE));
        assertThat(loaderCalls).hasValue(2);
    }

    @Test
    void load_shouldThrowPageLoadFailed_whenWaitingCallerInterrupted() {
        var waiter = waiterBehindHeldLeader(() -> coalescer.load(KEY, countingLoader(() -> PAGE)));

        waiter.interrupt(0);

        assertThat(waiter.awaitOutcomes()).singleElement()
                .satisfies(outcome -> assertThat(outcome.exceptionNow())
                        .isInstanceOf(PageLoadFailedException.class)
                        .hasCauseInstanceOf(InterruptedException.class));
    }

    @Test
    void load_shouldRestoreInterruptFlag_whenWaitingCallerInterrupted() {
        var interruptedAfterLoad = new AtomicBoolean();
        var waiter = waiterBehindHeldLeader(() -> {
            try {
                return coalescer.load(KEY, countingLoader(() -> PAGE));
            } finally {
                interruptedAfterLoad.set(Thread.currentThread().isInterrupted());
            }
        });

        waiter.interrupt(0);
        waiter.awaitOutcomes();

        assertThat(interruptedAfterLoad).isTrue();
    }

    @Test
    void load_shouldStillDeliverPageToLeader_whenWaitingCallerInterrupted() {
        var leader = startHeldLeader(() -> PAGE);
        var waiter = startParked(() -> coalescer.load(KEY, countingLoader(() -> PAGE)));
        waiter.interrupt(0);
        waiter.awaitOutcomes();

        release.countDown();

        assertThat(leader.awaitOutcomes()).singleElement()
                .satisfies(outcome -> assertThat(outcome.join())
                        .isSameAs(PAGE));
    }

    @Test
    void load_shouldRethrowOriginalErrorForWaiters_whenLoaderThrowsError() {
        var error = new StackOverflowError("loader blew the stack");
        startHeldLeader(() -> {
            throw error;
        });
        var waiter = startParked(() -> coalescer.load(KEY, countingLoader(() -> PAGE)));

        release.countDown();

        assertThat(waiter.awaitOutcomes()).singleElement()
                .satisfies(outcome -> assertThat(outcome.exceptionNow())
                        .isSameAs(error));
    }

    @Test
    void load_shouldRethrowErrorToLeader_whenLoaderThrowsError() {
        var error = new StackOverflowError("loader blew the stack");

        assertThatThrownBy(() -> coalescer.load(KEY, countingLoader(() -> {
            throw error;
        }))).isSameAs(error);
    }

    @Test
    void load_shouldReleaseWaiters_whenLoaderThrowsUndeclaredCheckedException() {
        var checked = new IOException("sneaky");
        var leader = startHeldLeader(() -> sneakyThrow(checked));
        var waiter = startParked(() -> coalescer.load(KEY, countingLoader(() -> PAGE)));

        release.countDown();

        assertThat(waiter.awaitOutcomes()).singleElement()
                .satisfies(outcome -> assertThat(outcome.exceptionNow())
                        .isInstanceOf(PageLoadFailedException.class)
                        .hasCause(checked));
        assertThat(leader.awaitOutcomes()).singleElement()
                .satisfies(outcome -> assertThat(outcome.exceptionNow())
                        .isInstanceOf(PageLoadFailedException.class)
                        .hasCause(checked));
    }

    @Test
    void load_shouldStartFreshLoad_whenCalledAfterFailedLoadCompleted() {
        var failedLoad = new IllegalStateException("first load fails");
        assertThatThrownBy(() -> coalescer.load(KEY, countingLoader(() -> {
            throw failedLoad;
        }))).isSameAs(failedLoad);

        var page = coalescer.load(KEY, countingLoader(() -> PAGE));

        assertThat(page).isSameAs(PAGE);
        assertThat(loaderCalls).hasValue(2);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> CachedPage sneakyThrow(Throwable failure) throws T {
        throw (T) failure;
    }

    private ConcurrentCallers<CachedPage> waiterBehindHeldLeader(Callable<CachedPage> call) {
        startHeldLeader(() -> PAGE);
        return startParked(call);
    }

    private ConcurrentCallers<CachedPage> startHeldLeader(Supplier<CachedPage> result) {
        return startParked(() -> coalescer.load(KEY, heldLoader(result)));
    }

    private static ConcurrentCallers<CachedPage> startParked(Callable<CachedPage> call) {
        var callers = ConcurrentCallers.start(1, call);
        callers.awaitAllParkedInside(PageLoadCoalescer.class);
        return callers;
    }

    private Supplier<CachedPage> countingLoader(Supplier<CachedPage> result) {
        return () -> {
            loaderCalls.incrementAndGet();
            return result.get();
        };
    }

    private Supplier<CachedPage> heldLoader(Supplier<CachedPage> result) {
        return countingLoader(() -> {
            awaitRelease();
            return result.get();
        });
    }

    private void awaitRelease() {
        try {
            release.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Held loader interrupted", e);
        }
    }
}
