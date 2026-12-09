package com.platform.storefront.ai;

import static java.util.function.Predicate.not;

import com.google.genai.Models;
import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.ThinkingConfig;
import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.service.catalog.Placement;
import com.platform.storefront.service.catalog.PlacementRequest;
import com.platform.storefront.service.catalog.ProductPlacementAdvisor;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class GeminiProductPlacementAdvisor implements ProductPlacementAdvisor {

    private static final Logger LOG = LoggerFactory.getLogger(GeminiProductPlacementAdvisor.class);
    private static final String JSON_MIME_TYPE = "application/json";
    private static final String ACCEPTED = "accepted";

    private final ObjectProvider<Models> models;
    private final AiProperties properties;
    private final PlacementPromptBuilder promptBuilder;
    private final PlacementSchemaFactory schemaFactory;
    private final PlacementAnswerValidator answerValidator;
    private final CircuitBreaker circuitBreaker;
    private final Retry retry;

    @Override
    public Placement advise(PlacementRequest request) {
        var attempts = new AtomicInteger();
        try {
            return guardedCall(request, attempts).get();
        } catch (ProductPlacementException e) {
            throw e;
        } catch (ApiException e) {
            throw ProductPlacementException.rejectedByModelApi(properties.model(), attempts.get(), e.code(),
                    e.status());
        } catch (InvalidPlacementAnswerException | CallNotPermittedException e) {
            throw ProductPlacementException.failedAfterAttempts(properties.model(), attempts.get(), e);
        } catch (RuntimeException e) {
            throw ProductPlacementException.failedWith(properties.model(), attempts.get(), e);
        }
    }

    private Supplier<Placement> guardedCall(PlacementRequest request, AtomicInteger attempts) {
        var call = promptBuilder.build(request);
        var config = generationConfig(call);
        var modelClient = modelClient();
        return Retry.decorateSupplier(
                retry,
                CircuitBreaker.decorateSupplier(
                        circuitBreaker, () -> attempt(modelClient, call, config, attempts.incrementAndGet())));
    }

    private Models modelClient() {
        try {
            return models.getObject();
        } catch (RuntimeException e) {
            LOG.atError()
                    .addKeyValue("model", properties.model())
                    .addKeyValue("failure", e.getClass().getSimpleName())
                    .log("Model client is not available");
            throw ProductPlacementException.misconfigured(properties.model());
        }
    }

    private GenerateContentConfig generationConfig(PromptedCall call) {
        return GenerateContentConfig.builder()
                .systemInstruction(call.systemInstruction())
                .thinkingConfig(ThinkingConfig.builder().thinkingLevel(properties.thinkingLevel()))
                .responseMimeType(JSON_MIME_TYPE)
                .responseSchema(schemaFactory.create(call.numbering()))
                .build();
    }

    private Placement attempt(Models modelClient, PromptedCall call, GenerateContentConfig config, int attempt) {
        var startedAt = System.nanoTime();
        try {
            var response = modelClient.generateContent(properties.model(), call.contents(), config);
            var placement = answerValidator.validate(answerText(response), call.numbering());
            logAttempt(attempt, ACCEPTED, startedAt);
            return placement;
        } catch (ApiException | GenAiIOException | InvalidPlacementAnswerException e) {
            logAttempt(attempt, e.getClass().getSimpleName(), startedAt);
            throw e;
        }
    }

    private static String answerText(GenerateContentResponse response) {
        return Optional.ofNullable(response.text())
                .filter(not(String::isBlank))
                .orElseThrow(() -> new InvalidPlacementAnswerException("The model returned no answer text"));
    }

    private void logAttempt(int attempt, String outcome, long startedAt) {
        var level = ACCEPTED.equals(outcome) ? LOG.atInfo() : LOG.atWarn();
        level.addKeyValue("model", properties.model())
                .addKeyValue("attempt", attempt)
                .addKeyValue("outcome", outcome)
                .addKeyValue("durationMs", Duration.ofNanos(System.nanoTime() - startedAt).toMillis())
                .log("Product placement attempt finished");
    }
}
