package com.platform.storefront.config.ai;

import static java.util.function.Predicate.not;

import com.google.genai.Client;
import com.google.genai.Models;
import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import com.platform.storefront.ai.InvalidPlacementAnswerException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.time.Duration;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

@Configuration(proxyBeanMethods = false)
class GeminiClientConfig {

    private static final String RESILIENCE_NAME = "gemini";
    private static final int SINGLE_SDK_ATTEMPT = 1;
    private static final int HTTP_SERVER_ERROR_FROM = 500;
    private static final int HTTP_TOO_MANY_REQUESTS = 429;

    @Bean
    @Lazy
    Client geminiClient(AiProperties properties) {
        return Client.builder()
                .vertexAI(true)
                .project(requiredProjectId(properties))
                .location(properties.location())
                .httpOptions(httpOptions(properties.timeout()))
                .build();
    }

    @Bean
    @Lazy
    Models geminiModels(Client geminiClient) {
        return geminiClient.models;
    }

    @Bean
    CircuitBreaker geminiCircuitBreaker(AiProperties properties) {
        var settings = properties.circuitBreaker();
        var config = CircuitBreakerConfig.custom()
                .slidingWindowSize(settings.slidingWindowSize())
                .minimumNumberOfCalls(settings.minimumNumberOfCalls())
                .failureRateThreshold(settings.failureRateThreshold())
                .waitDurationInOpenState(settings.waitInOpenState())
                .permittedNumberOfCallsInHalfOpenState(settings.halfOpenCalls())
                .build();
        return CircuitBreaker.of(RESILIENCE_NAME, config);
    }

    @Bean
    Retry geminiRetry(AiProperties properties) {
        var config = RetryConfig.custom()
                .maxAttempts(properties.maxAttempts())
                .waitDuration(properties.retryWait())
                .ignoreExceptions(CallNotPermittedException.class)
                .retryOnException(GeminiClientConfig::isTransient)
                .build();
        return Retry.of(RESILIENCE_NAME, config);
    }

    private static boolean isTransient(Throwable failure) {
        if (failure instanceof ApiException apiException) {
            return apiException.code() >= HTTP_SERVER_ERROR_FROM || apiException.code() == HTTP_TOO_MANY_REQUESTS;
        }
        return failure instanceof GenAiIOException || failure instanceof InvalidPlacementAnswerException;
    }

    private static String requiredProjectId(AiProperties properties) {
        return Optional.ofNullable(properties.projectId())
                .filter(not(String::isBlank))
                .orElseThrow(() -> new AiConfigurationException(
                        "storefront.ai.project-id is not set; provide it through STOREFRONT_VERTEX_PROJECT_ID"));
    }

    private static HttpOptions httpOptions(Duration timeout) {
        return HttpOptions.builder()
                .timeout(Math.toIntExact(timeout.toMillis()))
                .retryOptions(HttpRetryOptions.builder().attempts(SINGLE_SDK_ATTEMPT).build())
                .build();
    }
}
