package com.platform.storefront.fixture;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

public final class ConcurrentCallers<T> {

    private static final Duration SETTLE_TIMEOUT = Duration.ofSeconds(10);

    private final List<Thread> threads;
    private final List<CompletableFuture<T>> outcomes;

    private ConcurrentCallers(int count, Callable<T> call) {
        outcomes = IntStream.range(0, count).mapToObj(index -> new CompletableFuture<T>()).toList();
        threads = outcomes.stream().map(outcome -> Thread.ofPlatform().unstarted(() -> run(call, outcome))).toList();
    }

    public static <T> ConcurrentCallers<T> start(int count, Callable<T> call) {
        var callers = new ConcurrentCallers<>(count, call);
        callers.threads.forEach(Thread::start);
        return callers;
    }

    public void awaitAllParkedInside(Class<?> type) {
        await().atMost(SETTLE_TIMEOUT).until(() -> threads.stream().allMatch(thread -> isParkedInside(thread, type)));
    }

    public void awaitAllHeldInside(Class<?> type) {
        await().atMost(SETTLE_TIMEOUT).until(() -> threads.stream().allMatch(thread -> isHeldInside(thread, type)));
    }

    public void interrupt(int index) {
        threads.get(index).interrupt();
    }

    public List<CompletableFuture<T>> awaitOutcomes() {
        await().atMost(SETTLE_TIMEOUT).until(() -> outcomes.stream().allMatch(CompletableFuture::isDone));
        return outcomes;
    }

    private static boolean isParkedInside(Thread thread, Class<?> type) {
        return thread.getState() == Thread.State.WAITING && isInside(thread, type);
    }

    private static boolean isHeldInside(Thread thread, Class<?> type) {
        var state = thread.getState();
        return (state == Thread.State.WAITING || state == Thread.State.BLOCKED) && isInside(thread, type);
    }

    private static boolean isInside(Thread thread, Class<?> type) {
        return Arrays.stream(thread.getStackTrace()).anyMatch(frame -> frame.getClassName().equals(type.getName()));
    }

    private static <T> void run(Callable<T> call, CompletableFuture<T> outcome) {
        try {
            outcome.complete(call.call());
        } catch (Exception | Error e) {
            outcome.completeExceptionally(e);
        }
    }
}
