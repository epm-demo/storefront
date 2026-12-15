package com.platform.storefront.ai;

import static com.platform.storefront.ai.ClaudeMessages.answer;
import static com.platform.storefront.ai.ClaudeMessages.apiError;
import static com.platform.storefront.ai.ClaudeMessages.stoppedWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.services.blocking.MessageService;
import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.config.ai.ClaudeResilienceFixtures;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.service.catalog.FolderPath;
import com.platform.storefront.service.catalog.Placement.ExistingFolderPlacement;
import com.platform.storefront.service.catalog.Placement.NewFolderPlacement;
import com.platform.storefront.service.catalog.PlacementRequest;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.OngoingStubbing;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.ObjectProvider;

class ClaudeProductPlacementAdvisorTest {

    private static final int SLOTS = 3;
    private static final String SECRET = "secret-workspace-123";
    private static final String FAKE_CREDENTIAL = "fake-credential-4711";
    private static final String VALID_ANSWER = "{\"storefrontName\":\"Orange juice\",\"description\":\"A juice.\",\"directoryId\":\"2\"}";
    private static final String NEW_FOLDER_ANSWER = "{\"storefrontName\":\"Apple juice\",\"description\":\"A juice.\","
            + "\"parentDirectoryId\":\"1\",\"newFolderPath\":\"Fresh > Apple\"}";
    private static final String INVALID_ANSWER = "{\"storefrontName\":\"Orange juice\"}";

    private final MessageService messages = mock(MessageService.class);
    private ObjectProvider<MessageService> provider;
    private AiProperties properties;
    private CircuitBreaker circuitBreaker;
    private Bulkhead bulkhead;
    private ClaudeProductPlacementAdvisor advisor;
    private PlacementRequest request;

    @BeforeEach
    void setUp() {
        provider = mockProvider();
        properties = AiTestFixtures.properties();
        circuitBreaker = ClaudeResilienceFixtures.productionCircuitBreaker(properties);
        bulkhead = ClaudeResilienceFixtures.productionBulkhead(properties);
        advisor = advisorWith(new PlacementPromptBuilder(properties), new PlacementSchemaFactory());
        request = new PlacementRequest("Juice", "Drinks", List.of(
                new FolderPath("id-snacks", "Snacks"),
                new FolderPath("id-bev", "Beverages"),
                new FolderPath("id-bev-juice", "Beverages > Juices")));
    }

    @Test
    void advise_shouldSendConfiguredModelEffortMaxTokensAndSchema_whenCalled() {
        whenModelAnswers(answer(VALID_ANSWER));

        advisor.advise(request);

        var params = ArgumentCaptor.forClass(MessageCreateParams.class);
        verify(messages).create(params.capture());
        var sent = params.getValue();
        assertThat(sent.model().asString()).isEqualTo(AiTestFixtures.MODEL);
        assertThat(sent.maxTokens()).isEqualTo(AiTestFixtures.MAX_TOKENS);
        assertThat(sent.thinking().orElseThrow().isDisabled()).isTrue();
        var outputConfig = sent.outputConfig().orElseThrow();
        assertThat(outputConfig.effort()).contains(OutputConfig.Effort.LOW);
        assertThat(outputConfig.format()
                .orElseThrow()
                .schema()
                ._additionalProperties()
                .get("anyOf")
                .convert(List.class)).hasSize(2);
        assertThat(sent.system().orElseThrow().asString()).isEqualTo(AiTestFixtures.SYSTEM_PROMPT);
        assertThat(sent.messages().getLast().isUser()).isTrue();
    }

    @Test
    void advise_shouldMapNumberedAnswerBackToFolderIds_whenModelPicksExistingFolder() {
        whenModelAnswers(answer(VALID_ANSWER));

        var placement = advisor.advise(request);

        assertThat(placement).isEqualTo(new ExistingFolderPlacement("Orange juice", "A juice.", "id-bev-juice"));
    }

    @Test
    void advise_shouldMapParentNumberAndSplitPath_whenModelProposesNewFolder() {
        whenModelAnswers(answer(NEW_FOLDER_ANSWER));

        var placement = advisor.advise(request);

        assertThat(placement).isEqualTo(
                new NewFolderPlacement("Apple juice", "A juice.", "id-bev", List.of("Fresh", "Apple")));
    }

    @Test
    void advise_shouldPlaceUnderRoot_whenModelProposesTopLevelFolder() {
        whenModelAnswers(answer(NEW_FOLDER_ANSWER.replace("\"1\"", "\"0\"")));

        var placement = (NewFolderPlacement) advisor.advise(request);

        assertThat(placement.parentFolderId()).isEqualTo(Folders.ROOT_ID);
    }

    @Test
    void advise_shouldReadAnswerAfterThinkingBlock_whenModelThinksFirst() {
        whenModelAnswers(ClaudeMessages.thoughtThenAnswer(VALID_ANSWER));

        var placement = advisor.advise(request);

        assertThat(placement.storefrontName()).isEqualTo("Orange juice");
    }

    @ParameterizedTest
    @ValueSource(strings = {ClaudeMessages.REFUSAL, ClaudeMessages.MAX_TOKENS})
    void advise_shouldFailAfterOneAttemptNamingStopReason_whenModelStopsWithoutAnswer(String stopReason) {
        whenModelAnswers(stoppedWith(stopReason));

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("1 attempt")
                .hasMessageContaining("stopped with " + stopReason)
                .hasNoCause();
        verifyModelCalls(1);
    }

    @Test
    void advise_shouldDistinguishRefusalFromTruncation_whenModelStopsWithoutAnswer() {
        whenModelAnswers(stoppedWith(ClaudeMessages.REFUSAL), stoppedWith(ClaudeMessages.MAX_TOKENS));

        var refused = catchThrowableOfType(ProductPlacementException.class, () -> advisor.advise(request));
        var truncated = catchThrowableOfType(ProductPlacementException.class, () -> advisor.advise(request));

        assertThat(refused.getMessage()).isNotEqualTo(truncated.getMessage());
    }

    @Test
    void advise_shouldRetryOnce_whenFirstAttemptFails() {
        when(messages.create(any(MessageCreateParams.class)))
                .thenThrow(new AnthropicIoException("boom"))
                .thenReturn(answer(VALID_ANSWER));

        var placement = advisor.advise(request);

        assertThat(placement.storefrontName()).isEqualTo("Orange juice");
        verifyModelCalls(2);
    }

    @Test
    void advise_shouldNotRetry_whenFirstAnswerIsInvalid() {
        whenModelAnswers(answer(INVALID_ANSWER), answer(VALID_ANSWER));

        assertThatThrownBy(() -> advisor.advise(request)).isInstanceOf(ProductPlacementException.class);
        verifyModelCalls(1);
    }

    @Test
    void advise_shouldNotRetry_whenFirstAnswerIsNotJson() {
        whenModelAnswers(answer("Orange juice goes into folder 2"), answer(VALID_ANSWER));

        assertThatThrownBy(() -> advisor.advise(request)).isInstanceOf(ProductPlacementException.class);
        verifyModelCalls(1);
    }

    @Test
    void advise_shouldFailWithInvalidAnswerCause_whenModelAnswersWithoutJson() {
        whenModelAnswers(answer("not json"));

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("1 attempt")
                .hasCauseInstanceOf(InvalidPlacementAnswerException.class);
    }

    @Test
    void advise_shouldNotRetry_whenModelReturnsNoText() {
        whenModelAnswers(ClaudeMessages.emptyAnswer(), answer(VALID_ANSWER));

        assertThatThrownBy(() -> advisor.advise(request)).isInstanceOf(ProductPlacementException.class);
        verifyModelCalls(1);
    }

    @Test
    void advise_shouldThrowAfterTwoAttempts_whenModelKeepsFailing() {
        whenModelFails(new AnthropicIoException("boom"));

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("2 attempt");
        verifyModelCalls(2);
    }

    @Test
    void advise_shouldKeepCircuitBreakerClosed_whenManyAnswersAreInvalid() {
        whenModelAnswers(answer(INVALID_ANSWER));

        IntStream.range(0, 20)
                .forEach(call -> assertThatThrownBy(() -> advisor.advise(request))
                        .isInstanceOf(ProductPlacementException.class));

        assertThat(circuitBreaker.getMetrics().getNumberOfFailedCalls()).isZero();
        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        verifyModelCalls(20);
    }

    @Test
    void advise_shouldFailWithoutCallingModel_whenCircuitBreakerOpen() {
        circuitBreaker.transitionToOpenState();

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        verify(messages, never()).create(any(MessageCreateParams.class));
    }

    @Test
    void advise_shouldRejectExtraCall_whenAllSlotsAreHeldBySlowModel() throws Exception {
        var release = new CountDownLatch(1);
        var started = new CountDownLatch(SLOTS);
        when(messages.create(any(MessageCreateParams.class)))
                .thenAnswer(invocation -> {
                    started.countDown();
                    release.await();
                    return answer(VALID_ANSWER);
                });
        var pool = Executors.newFixedThreadPool(SLOTS);
        try {
            var held = IntStream.range(0, SLOTS).mapToObj(i -> pool.submit(() -> advisor.advise(request))).toList();
            started.await();

            var startedAt = System.nanoTime();
            var failure = catchThrowableOfType(ProductPlacementException.class, () -> advisor.advise(request));
            var waitedMs = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();

            assertThat(failure).hasCauseInstanceOf(BulkheadFullException.class);
            assertThat(waitedMs).isGreaterThanOrEqualTo(properties.bulkhead().maxWait().toMillis() - 20);
            release.countDown();
            for (var call : held) {
                assertThat(call.get().storefrontName()).isEqualTo("Orange juice");
            }
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void advise_shouldNotRetryOrCallModel_whenBulkheadIsFull() {
        var occupied = occupyAllSlots();

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasCauseInstanceOf(BulkheadFullException.class)
                .hasMessageContaining("slots are busy");

        verifyModelCalls(0);
        assertThat(bulkhead.getMetrics().getAvailableConcurrentCalls()).isZero();
        occupied.run();
    }

    @Test
    void advise_shouldKeepCircuitBreakerUntouched_whenBulkheadIsFull() {
        var occupied = occupyAllSlots();

        assertThatThrownBy(() -> advisor.advise(request)).isInstanceOf(ProductPlacementException.class);

        var metrics = circuitBreaker.getMetrics();
        assertThat(metrics.getNumberOfFailedCalls()).isZero();
        assertThat(metrics.getNumberOfSuccessfulCalls()).isZero();
        assertThat(metrics.getNumberOfNotPermittedCalls()).isZero();
        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        occupied.run();
    }

    @Test
    void advise_shouldTakeSlotAgainOnRetry_whenFirstAttemptFails() {
        var slotsDuringAttempts = new ArrayList<Integer>();
        when(messages.create(any(MessageCreateParams.class)))
                .thenAnswer(invocation -> {
                    slotsDuringAttempts.add(bulkhead.getMetrics().getAvailableConcurrentCalls());
                    if (slotsDuringAttempts.size() == 1) {
                        throw new AnthropicIoException("boom");
                    }
                    return answer(VALID_ANSWER);
                });

        advisor.advise(request);

        assertThat(slotsDuringAttempts).containsExactly(SLOTS - 1, SLOTS - 1);
        assertThat(bulkhead.getMetrics().getAvailableConcurrentCalls()).isEqualTo(SLOTS);
    }

    @ParameterizedTest
    @MethodSource("failedAttempts")
    void advise_shouldCountEveryFailedAttemptInCircuitBreaker_whenModelFails(
            UnaryOperator<OngoingStubbing<Message>> modelOutcome, int expectedAttempts) {
        modelOutcome.apply(when(messages.create(any(MessageCreateParams.class))));

        assertThatThrownBy(() -> advisor.advise(request)).isInstanceOf(ProductPlacementException.class);

        assertThat(circuitBreaker.getMetrics().getNumberOfFailedCalls()).isEqualTo(expectedAttempts);
    }

    @Test
    void advise_shouldNotLeakApiErrorMessage_whenSdkRejectsCall() {
        whenModelFails(apiError(403, SECRET));

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("403")
                .hasMessageNotContaining(SECRET)
                .hasMessageNotContaining("rejected:");
    }

    @Test
    void advise_shouldNotLeakSdkIoMessage_whenTransportFails() {
        whenModelFails(new AnthropicIoException("failed for " + SECRET));

        var failure = catchThrowableOfType(ProductPlacementException.class, () -> advisor.advise(request));

        assertThat(causeChain(failure))
                .isNotEmpty()
                .extracting(Throwable::getMessage)
                .allSatisfy(message -> assertThat(message).doesNotContain(SECRET));
    }

    @Test
    void advise_shouldAttachNoCause_whenTransportFails() {
        whenModelFails(new AnthropicIoException("failed for " + SECRET));

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasNoCause();
    }

    @ParameterizedTest
    @MethodSource("modelClientFailures")
    void advise_shouldThrowPlacementExceptionWithoutCause_whenModelClientUnavailable(RuntimeException failure) {
        when(provider.getObject()).thenThrow(failure);

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasNoCause();
    }

    @ParameterizedTest
    @MethodSource("modelClientFailures")
    void advise_shouldNotLeakCredentialDetails_whenModelClientUnavailable(RuntimeException failure) {
        when(provider.getObject()).thenThrow(failure);

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining(AiTestFixtures.MODEL)
                .hasMessageNotContaining(FAKE_CREDENTIAL)
                .hasMessageNotContaining("ANTHROPIC_API_KEY");
    }

    @ParameterizedTest
    @MethodSource("modelClientFailures")
    void advise_shouldObtainModelClientOnceWithoutCallingModel_whenModelClientUnavailable(RuntimeException failure) {
        when(provider.getObject()).thenThrow(failure);

        assertThatThrownBy(() -> advisor.advise(request)).isInstanceOf(ProductPlacementException.class);

        verify(provider, times(1)).getObject();
        verifyModelCalls(0);
    }

    @ParameterizedTest
    @MethodSource("transientApiErrorCodes")
    void advise_shouldRetryOnce_whenApiErrorIsTransient(int code) {
        when(messages.create(any(MessageCreateParams.class)))
                .thenThrow(apiError(code, SECRET))
                .thenReturn(answer(VALID_ANSWER));

        var placement = advisor.advise(request);

        assertThat(placement.storefrontName()).isEqualTo("Orange juice");
        verifyModelCalls(2);
    }

    @ParameterizedTest
    @MethodSource("transientApiErrorCodes")
    void advise_shouldThrowAfterTwoAttempts_whenTransientApiErrorPersists(int code) {
        whenModelFails(apiError(code, SECRET));

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("2 attempt")
                .hasMessageContaining(String.valueOf(code));
        verifyModelCalls(2);
    }

    @ParameterizedTest
    @MethodSource("clientApiErrorCodes")
    void advise_shouldFailAfterOneAttemptNamingStatusAndType_whenApiErrorIsClientError(int code) {
        whenModelFails(apiError(code, SECRET));

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("1 attempt")
                .hasMessageContaining(code + " " + ClaudeMessages.errorTypeOf(code));
        verifyModelCalls(1);
    }

    @Test
    void advise_shouldNameUnclassifiedError_whenApiErrorHasNoType() {
        var untyped = BadRequestException.builder()
                .headers(Headers.builder().build())
                .body(JsonValue.from(Map.of()))
                .build();
        whenModelFails(untyped);

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("400 unclassified_error");
    }

    @Test
    void advise_shouldNameOnlyFailureClass_whenPromptBuildingFails() {
        var promptBuilder = mock(PlacementPromptBuilder.class);
        when(promptBuilder.build(request)).thenThrow(new IllegalStateException("prompt failed for " + SECRET));

        assertThatThrownBy(() -> advisorWith(promptBuilder, new PlacementSchemaFactory()).advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining(IllegalStateException.class.getSimpleName())
                .hasMessageNotContaining(SECRET)
                .hasNoCause();
    }

    @Test
    void advise_shouldBuildPromptOnceWithoutCallingModel_whenPromptBuildingFails() {
        var promptBuilder = mock(PlacementPromptBuilder.class);
        when(promptBuilder.build(request)).thenThrow(new IllegalStateException("prompt failed for " + SECRET));

        assertThatThrownBy(() -> advisorWith(promptBuilder, new PlacementSchemaFactory()).advise(request))
                .isInstanceOf(ProductPlacementException.class);

        verify(promptBuilder, times(1)).build(request);
        verifyModelCalls(0);
    }

    @Test
    void advise_shouldNameOnlyFailureClass_whenSchemaBuildingFails() {
        var schemaFactory = mock(PlacementSchemaFactory.class);
        when(schemaFactory.create(any(NumberedTree.class)))
                .thenThrow(new IllegalArgumentException("schema failed for " + SECRET));

        assertThatThrownBy(() -> advisorWith(new PlacementPromptBuilder(properties), schemaFactory).advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining(IllegalArgumentException.class.getSimpleName())
                .hasMessageNotContaining(SECRET)
                .hasNoCause();
    }

    @Test
    void advise_shouldBuildSchemaOnceWithoutCallingModel_whenSchemaBuildingFails() {
        var schemaFactory = mock(PlacementSchemaFactory.class);
        when(schemaFactory.create(any(NumberedTree.class)))
                .thenThrow(new IllegalArgumentException("schema failed for " + SECRET));

        assertThatThrownBy(() -> advisorWith(new PlacementPromptBuilder(properties), schemaFactory).advise(request))
                .isInstanceOf(ProductPlacementException.class);

        verify(schemaFactory, times(1)).create(any(NumberedTree.class));
        verifyModelCalls(0);
    }

    private static Stream<Named<RuntimeException>> modelClientFailures() {
        return Stream.of(
                Named.of("missing api key", new BeanCreationException("claudeClient",
                        "ANTHROPIC_API_KEY is not set, tried " + FAKE_CREDENTIAL)),
                Named.of("client construction problem", new BeanCreationException("claudeClient",
                        "cannot build client with " + FAKE_CREDENTIAL,
                        new IllegalStateException("credential " + FAKE_CREDENTIAL))));
    }

    private static Stream<Integer> transientApiErrorCodes() {
        return Stream.of(408, 429, 500, 503, 504, 529);
    }

    private static Stream<Integer> clientApiErrorCodes() {
        return Stream.of(400, 401, 403, 404);
    }

    private static Stream<Arguments> failedAttempts() {
        return Stream.of(
                arguments(outcome("server error", stub -> stub.thenThrow(apiError(500, SECRET))), 2),
                arguments(outcome("overloaded", stub -> stub.thenThrow(apiError(529, SECRET))), 2),
                arguments(outcome("rate limited", stub -> stub.thenThrow(apiError(429, SECRET))), 2),
                arguments(outcome("client error", stub -> stub.thenThrow(apiError(400, SECRET))), 1),
                arguments(outcome("transport failure", stub -> stub.thenThrow(new AnthropicIoException("boom"))), 2),
                arguments(outcome("refusal", stub -> stub.thenReturn(stoppedWith(ClaudeMessages.REFUSAL))), 1));
    }

    private static Named<UnaryOperator<OngoingStubbing<Message>>> outcome(String name,
            UnaryOperator<OngoingStubbing<Message>> stubbing) {
        return Named.of(name, stubbing);
    }

    private static List<Throwable> causeChain(Throwable failure) {
        return Stream.iterate(failure, Objects::nonNull, Throwable::getCause).toList();
    }

    private void whenModelFails(RuntimeException failure) {
        when(messages.create(any(MessageCreateParams.class))).thenThrow(failure);
    }

    private Runnable occupyAllSlots() {
        IntStream.range(0, SLOTS).forEach(slot -> bulkhead.acquirePermission());
        return () -> IntStream.range(0, SLOTS).forEach(slot -> bulkhead.onComplete());
    }

    private ClaudeProductPlacementAdvisor advisorWith(PlacementPromptBuilder promptBuilder,
            PlacementSchemaFactory schemaFactory) {
        return new ClaudeProductPlacementAdvisor(
                provider,
                properties,
                promptBuilder,
                schemaFactory,
                new PlacementAnswerValidator(),
                circuitBreaker,
                bulkhead,
                ClaudeResilienceFixtures.productionRetry(properties));
    }

    @SuppressWarnings("unchecked")
    private ObjectProvider<MessageService> mockProvider() {
        ObjectProvider<MessageService> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(messages);
        return provider;
    }

    private void whenModelAnswers(Message first, Message... rest) {
        when(messages.create(any(MessageCreateParams.class))).thenReturn(first, rest);
    }

    private void verifyModelCalls(int times) {
        verify(messages, times(times)).create(any(MessageCreateParams.class));
    }
}
