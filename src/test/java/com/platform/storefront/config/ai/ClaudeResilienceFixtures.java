package com.platform.storefront.config.ai;

import com.anthropic.services.blocking.MessageService;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;

public final class ClaudeResilienceFixtures {

    private ClaudeResilienceFixtures() {}

    public static Retry productionRetry(AiProperties properties) {
        return new ClaudeClientConfig().claudeRetry(properties);
    }

    public static Bulkhead productionBulkhead(AiProperties properties) {
        return new ClaudeClientConfig().claudeBulkhead(properties);
    }

    public static MessageService productionMessages(AiProperties properties) {
        var config = new ClaudeClientConfig();
        return config.claudeMessages(config.claudeClient(properties));
    }

    public static CircuitBreaker productionCircuitBreaker(AiProperties properties) {
        return new ClaudeClientConfig().claudeCircuitBreaker(properties);
    }
}
