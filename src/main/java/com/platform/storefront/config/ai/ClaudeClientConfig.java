package com.platform.storefront.config.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.InternalServerException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.RequestTimeoutException;
import com.anthropic.services.blocking.MessageService;
import com.platform.storefront.ai.InvalidPlacementAnswerException;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

@Configuration(proxyBeanMethods = false)
class ClaudeClientConfig {

    private static final String RESILIENCE_NAME = "product-placement";
    private static final int NO_SDK_RETRIES = 0;

    @Bean
    @Lazy
    AnthropicClient claudeClient(AiProperties properties) {
        return AnthropicOkHttpClient.builder()
                .fromEnv()
                .timeout(properties.timeout())
                .maxRetries(NO_SDK_RETRIES)
                .build();
    }

    @Bean
    @Lazy
    MessageService claudeMessages(AnthropicClient claudeClient) {
        return claudeClient.messages();
    }

    @Bean
    CircuitBreaker claudeCircuitBreaker(AiProperties properties) {
        var settings = properties.circuitBreaker();
        var config = CircuitBreakerConfig.custom()
                .slidingWindowSize(settings.slidingWindowSize())
                .minimumNumberOfCalls(settings.minimumNumberOfCalls())
                .failureRateThreshold(settings.failureRateThreshold())
                .waitDurationInOpenState(settings.waitInOpenState())
                .permittedNumberOfCallsInHalfOpenState(settings.halfOpenCalls())
                .ignoreExceptions(BulkheadFullException.class)
                .build();
        return CircuitBreaker.of(RESILIENCE_NAME, config);
    }

    @Bean
    Bulkhead claudeBulkhead(AiProperties properties) {
        var settings = properties.bulkhead();
        var config = BulkheadConfig.custom()
                .maxConcurrentCalls(settings.maxConcurrentCalls())
                .maxWaitDuration(settings.maxWait())
                .build();
        return Bulkhead.of(RESILIENCE_NAME, config);
    }

    @Bean
    Retry claudeRetry(AiProperties properties) {
        var config = RetryConfig.custom()
                .maxAttempts(properties.maxAttempts())
                .waitDuration(properties.retryWait())
                .ignoreExceptions(CallNotPermittedException.class, BulkheadFullException.class)
                .retryOnException(ClaudeClientConfig::isTransient)
                .build();
        return Retry.of(RESILIENCE_NAME, config);
    }

    private static boolean isTransient(Throwable failure) {
        return failure instanceof RateLimitException
                || failure instanceof InternalServerException
                || failure instanceof RequestTimeoutException
                || failure instanceof AnthropicIoException
                || failure instanceof InvalidPlacementAnswerException;
    }
}
