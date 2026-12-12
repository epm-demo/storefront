package com.platform.storefront.ai;

import static java.util.function.Predicate.not;

import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.ErrorType;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlock;
import com.anthropic.services.blocking.MessageService;
import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.service.catalog.Placement;
import com.platform.storefront.service.catalog.PlacementRequest;
import com.platform.storefront.service.catalog.ProductPlacementAdvisor;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ClaudeProductPlacementAdvisor implements ProductPlacementAdvisor {

    private static final Logger LOG = LoggerFactory.getLogger(ClaudeProductPlacementAdvisor.class);
    private static final String ACCEPTED = "accepted";
    private static final String UNCLASSIFIED_ERROR = "unclassified_error";

    private final ObjectProvider<MessageService> messages;
    private final AiProperties properties;
    private final PlacementPromptBuilder promptBuilder;
    private final PlacementSchemaFactory schemaFactory;
    private final PlacementAnswerValidator answerValidator;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;
    private final Retry retry;

    @Override
    public Placement advise(PlacementRequest request) {
        var attempts = new AtomicInteger();
        try {
            return guardedCall(request, attempts).get();
        } catch (ProductPlacementException e) {
            throw e;
        } catch (AnthropicServiceException e) {
            throw ProductPlacementException.rejectedByModelApi(properties.model(), attempts.get(), e.statusCode(),
                    e.type().map(ErrorType::asString).orElse(UNCLASSIFIED_ERROR));
        } catch (ModelStoppedException e) {
            throw ProductPlacementException.stoppedWithoutAnswer(properties.model(), attempts.get(), e.stopReason());
        } catch (BulkheadFullException e) {
            logRejectedByBulkhead();
            throw ProductPlacementException.rejectedByBulkhead(properties.model(), e);
        } catch (InvalidPlacementAnswerException | CallNotPermittedException e) {
            throw ProductPlacementException.failedAfterAttempts(properties.model(), attempts.get(), e);
        } catch (RuntimeException e) {
            throw ProductPlacementException.failedWith(properties.model(), attempts.get(), e);
        }
    }

    private Supplier<Placement> guardedCall(PlacementRequest request, AtomicInteger attempts) {
        var call = promptBuilder.build(request);
        var params = messageParams(call);
        var messageService = messageService();
        return Retry.decorateSupplier(
                retry,
                CircuitBreaker.decorateSupplier(
                        circuitBreaker,
                        Bulkhead.decorateSupplier(
                                bulkhead, () -> attempt(messageService, params, call, attempts.incrementAndGet()))));
    }

    private void logRejectedByBulkhead() {
        LOG.atWarn()
                .addKeyValue("event", LogEvent.AI_CALL_REJECTED_BULKHEAD)
                .addKeyValue("model", properties.model())
                .addKeyValue("maxConcurrentCalls", bulkhead.getBulkheadConfig().getMaxConcurrentCalls())
                .log("Model call rejected because all slots are busy");
    }

    private MessageService messageService() {
        try {
            return messages.getObject();
        } catch (RuntimeException e) {
            LOG.atError()
                    .addKeyValue("model", properties.model())
                    .addKeyValue("failure", e.getClass().getSimpleName())
                    .log("Model client is not available");
            throw ProductPlacementException.misconfigured(properties.model());
        }
    }

    private MessageCreateParams messageParams(PromptedCall call) {
        var outputConfig = OutputConfig.builder()
                .effort(OutputConfig.Effort.of(properties.effort()))
                .format(schemaFactory.create(call.numbering()))
                .build();
        return MessageCreateParams.builder()
                .model(properties.model())
                .maxTokens(properties.maxTokens())
                .thinking(ThinkingSelector.select(properties.model(), properties.thinking()))
                .system(call.systemPrompt())
                .messages(call.messages())
                .outputConfig(outputConfig)
                .build();
    }

    private Placement attempt(MessageService messageService, MessageCreateParams params, PromptedCall call,
            int attempt) {
        var startedAt = System.nanoTime();
        try {
            var response = messageService.create(params);
            var placement = answerValidator.validate(answerText(response), call.numbering());
            logAttempt(attempt, ACCEPTED, startedAt);
            return placement;
        } catch (AnthropicServiceException | AnthropicIoException | ModelStoppedException
                | InvalidPlacementAnswerException e) {
            logAttempt(attempt, e.getClass().getSimpleName(), startedAt);
            throw e;
        }
    }

    private static String answerText(Message response) {
        requireFinishedTurn(response);
        var text = response.content()
                .stream()
                .flatMap(block -> block.text().stream())
                .map(TextBlock::text)
                .collect(Collectors.joining());
        return Optional.of(text)
                .filter(not(String::isBlank))
                .orElseThrow(() -> new InvalidPlacementAnswerException("The model returned no answer text"));
    }

    private static void requireFinishedTurn(Message response) {
        response.stopReason()
                .filter(not(StopReason.END_TURN::equals))
                .ifPresent(stopReason -> {
                    throw new ModelStoppedException(stopReason.asString());
                });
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
