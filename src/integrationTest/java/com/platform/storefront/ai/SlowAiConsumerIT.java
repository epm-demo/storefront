package com.platform.storefront.ai;

import static com.platform.storefront.support.SupplierEvents.CLIENT_CHANGED;
import static com.platform.storefront.support.SupplierEvents.clientChanged;
import static com.platform.storefront.support.SupplierEvents.envelope;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.services.blocking.MessageService;
import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.catalog.PlacementRequest;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.MessageBus;
import com.platform.storefront.support.SupplierEvents.ProductChange;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = {
        "storefront.ai.bulkhead.max-concurrent-calls=2",
        "storefront.ai.bulkhead.max-wait=300ms",
        "spring.cloud.aws.sqs.listener.max-delay-between-polls=1s"
})
class SlowAiConsumerIT extends IntegrationTest {

    private static final int SLOTS = 2;
    private static final int PRODUCT_EVENTS = 4;
    private static final Duration LONGEST_HOLD = QUEUE_SETTLE_TIMEOUT.multipliedBy(2);
    private static final int RECEIVES_UNTIL_SAVED = (int) LONGEST_HOLD.dividedBy(MessageBus.VISIBILITY_TIMEOUT) + 2;
    private static final int MAX_RECEIVE_COUNT = RECEIVES_UNTIL_SAVED * 2;
    private static final String EMAIL = "slow.ai.store@example.com";
    private static final String ANSWER = "{\"storefrontName\":\"Held product\",\"description\":\"Held description.\","
            + "\"parentDirectoryId\":\"0\",\"newFolderPath\":\"Folder %d\"}";

    @MockitoBean
    private MessageService messages;

    @Autowired
    private ObjectProvider<MessageService> messagesProvider;

    @Autowired
    private AiProperties properties;

    @Autowired
    private PlacementPromptBuilder promptBuilder;

    @Autowired
    private PlacementSchemaFactory schemaFactory;

    @Autowired
    private PlacementAnswerValidator answerValidator;

    @Autowired
    private CircuitBreaker claudeCircuitBreaker;

    @Autowired
    private Bulkhead claudeBulkhead;

    @Autowired
    private Retry claudeRetry;

    @Autowired
    private ProductRepository productRepository;

    private final CountDownLatch release = new CountDownLatch(1);
    private final AtomicInteger modelEntries = new AtomicInteger();
    private final AtomicInteger insideModel = new AtomicInteger();
    private final AtomicInteger maxInsideModel = new AtomicInteger();

    @BeforeEach
    void keepRejectedMessagesOutOfDeadLetterQueueUntilRelease() {
        bus.setMaxReceiveCount(MessageBus.STOREFRONT_QUEUE, MAX_RECEIVE_COUNT);
    }

    @AfterEach
    void restoreMaxReceiveCount() {
        bus.resetMaxReceiveCount(MessageBus.STOREFRONT_QUEUE);
    }

    @BeforeEach
    void routeAdvisorThroughRealResilience() {
        var advisor = new ClaudeProductPlacementAdvisor(messagesProvider, properties, promptBuilder, schemaFactory,
                answerValidator, claudeCircuitBreaker, claudeBulkhead, claudeRetry);
        when(placementAdvisor.advise(any()))
                .thenAnswer(invocation -> advisor.advise(invocation.<PlacementRequest>getArgument(0)));
        when(messages.create(any(MessageCreateParams.class))).thenAnswer(invocation -> heldModelAnswer());
    }

    @AfterEach
    void releaseHeldCalls() {
        release.countDown();
    }

    @Test
    void productChanged_shouldRejectExtraCallsAndSaveThemAfterRedelivery_whenAllAiSlotsAreHeld(CapturedOutput output) {
        var products = IntStream.range(0, PRODUCT_EVENTS)
                .mapToObj(i -> ProductChange.newProduct(UUID.randomUUID().toString()))
                .toList();

        products.forEach(product -> publishEvent(product.envelope()));

        await().atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> output.getAll().contains(LogEvent.AI_CALL_REJECTED_BULKHEAD.name()));
        assertThat(modelEntries.get()).isEqualTo(SLOTS);
        assertThat(maxInsideModel.get()).isEqualTo(SLOTS);

        publishEvent(envelope(CLIENT_CHANGED, clientChanged(UUID.randomUUID().toString(), "Slow AI store", EMAIL)));
        await().atMost(QUEUE_SETTLE_TIMEOUT).until(() -> cognito.getUserByEmail(EMAIL), Optional::isPresent);
        assertThat(release.getCount()).isEqualTo(1);
        assertThat(products).noneMatch(product -> productRepository.find(product.productId()).isPresent());

        release.countDown();

        await().atMost(DEAD_LETTER_TIMEOUT)
                .untilAsserted(() -> assertThat(products)
                        .allMatch(product -> productRepository.find(product.productId()).isPresent()));
        assertThat(tables.items(DynamoDbTables.CLIENTS)).hasSize(1);
    }

    private Message heldModelAnswer() throws InterruptedException {
        var entry = modelEntries.incrementAndGet();
        maxInsideModel.accumulateAndGet(insideModel.incrementAndGet(), Math::max);
        try {
            release.await();
        } finally {
            insideModel.decrementAndGet();
        }
        var textBlock = Map.of("type", "text", "text", ANSWER.formatted(entry), "citations", List.of());
        return JsonValue.from(Map.of(
                "id", "msg_held_" + entry,
                "type", "message",
                "role", "assistant",
                "model", properties.model(),
                "content", List.of(textBlock),
                "stop_reason", "end_turn",
                "usage", Map.of("input_tokens", 10, "output_tokens", 5)))
                .convert(Message.class);
    }
}
