package com.platform.storefront.config.ai;

import com.google.genai.Models;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;

public final class GeminiResilienceFixtures {

    private GeminiResilienceFixtures() {}

    public static Retry productionRetry(AiProperties properties) {
        return new GeminiClientConfig().geminiRetry(properties);
    }

    public static Models productionModels(AiProperties properties) {
        var config = new GeminiClientConfig();
        return config.geminiModels(config.geminiClient(properties));
    }

    public static CircuitBreaker productionCircuitBreaker(AiProperties properties) {
        return new GeminiClientConfig().geminiCircuitBreaker(properties);
    }
}
