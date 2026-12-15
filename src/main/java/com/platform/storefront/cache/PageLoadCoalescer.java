package com.platform.storefront.cache;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

@Component
public class PageLoadCoalescer {

    private final ConcurrentHashMap<String, CompletableFuture<CachedPage>> flights = new ConcurrentHashMap<>();

    public CachedPage load(String key, Supplier<CachedPage> loader) {
        var flight = new CompletableFuture<CachedPage>();
        var running = flights.putIfAbsent(key, flight);
        if (running != null) {
            return await(key, running);
        }
        return lead(key, flight, loader);
    }

    private CachedPage lead(String key, CompletableFuture<CachedPage> flight, Supplier<CachedPage> loader) {
        CachedPage page;
        try {
            page = loader.get();
        } catch (Throwable failure) {
            flights.remove(key, flight);
            flight.completeExceptionally(failure);
            throw asUnchecked(key, failure);
        }
        flights.remove(key, flight);
        flight.complete(page);
        return page;
    }

    private CachedPage await(String key, CompletableFuture<CachedPage> flight) {
        try {
            return flight.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PageLoadFailedException("Interrupted while waiting for page load " + key, e);
        } catch (ExecutionException e) {
            throw asUnchecked(key, e.getCause());
        }
    }

    private RuntimeException asUnchecked(String key, Throwable failure) {
        if (failure instanceof RuntimeException runtimeException) {
            return runtimeException;
        }
        if (failure instanceof Error error) {
            throw error;
        }
        return new PageLoadFailedException("Page load failed " + key, failure);
    }
}
