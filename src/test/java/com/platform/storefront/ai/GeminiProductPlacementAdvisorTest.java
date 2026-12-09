package com.platform.storefront.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.genai.Models;
import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.types.Candidate;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.Part;
import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.config.ai.GeminiResilienceFixtures;
import com.platform.storefront.service.catalog.FolderPath;
import com.platform.storefront.service.catalog.Placement.ExistingFolderPlacement;
import com.platform.storefront.service.catalog.PlacementRequest;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.OngoingStubbing;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.ObjectProvider;

class GeminiProductPlacementAdvisorTest {

    private static final String SECRET = "secret-project-123";
    private static final String FAKE_PROJECT_ID = "fake-project-4711";
    private static final String CREDENTIAL_PATH = "/home/example/.config/gcloud/application_default_credentials.json";
    private static final String VALID_ANSWER = "{\"storefrontName\":\"Orange juice\",\"description\":\"A juice.\",\"directoryId\":\"2\"}";
    private static final String INVALID_ANSWER = "{\"storefrontName\":\"Orange juice\"}";

    private final Models models = mock(Models.class);
    private ObjectProvider<Models> provider;
    private AiProperties properties;
    private CircuitBreaker circuitBreaker;
    private GeminiProductPlacementAdvisor advisor;
    private PlacementRequest request;

    @BeforeEach
    void setUp() {
        provider = mockProvider();
        properties = AiTestFixtures.properties();
        circuitBreaker = GeminiResilienceFixtures.productionCircuitBreaker(properties);
        advisor = advisorWith(new PlacementPromptBuilder(properties), new PlacementSchemaFactory());
        request = new PlacementRequest("Juice", "Drinks", List.of(
                new FolderPath("id-snacks", "Snacks"),
                new FolderPath("id-bev", "Beverages"),
                new FolderPath("id-bev-juice", "Beverages > Juices")));
    }

    @Test
    void advise_shouldSendConfiguredModelThinkingLevelAndSchema_whenCalled() {
        whenModelAnswers(response(VALID_ANSWER));

        advisor.advise(request);

        var config = ArgumentCaptor.forClass(GenerateContentConfig.class);
        var contents = ArgumentCaptor.<List<Content>>captor();
        verify(models).generateContent(eq(AiTestFixtures.MODEL), contents.capture(), config.capture());
        var sent = config.getValue();
        assertThat(sent.thinkingConfig().orElseThrow().thinkingLevel().orElseThrow().toString())
                .isEqualTo(AiTestFixtures.THINKING_LEVEL);
        assertThat(sent.responseMimeType()).contains("application/json");
        assertThat(sent.responseSchema().orElseThrow().anyOf().orElseThrow()).hasSize(2);
        assertThat(sent.systemInstruction().orElseThrow().parts().orElseThrow().getFirst().text())
                .contains(AiTestFixtures.SYSTEM_PROMPT);
        assertThat(contents.getValue()).isNotEmpty();
    }

    @Test
    void advise_shouldMapNumberedAnswerBackToFolderIds_whenModelAnswers() {
        whenModelAnswers(response(VALID_ANSWER));

        var placement = advisor.advise(request);

        assertThat(placement).isEqualTo(new ExistingFolderPlacement("Orange juice", "A juice.", "id-bev-juice"));
    }

    @Test
    void advise_shouldRetryOnce_whenFirstAttemptFails() {
        when(models.generateContent(eq(AiTestFixtures.MODEL), anyList(), any(GenerateContentConfig.class)))
                .thenThrow(new GenAiIOException("boom"))
                .thenReturn(response(VALID_ANSWER));

        var placement = advisor.advise(request);

        assertThat(placement.storefrontName()).isEqualTo("Orange juice");
        verifyModelCalls(2);
    }

    @Test
    void advise_shouldRetryOnce_whenFirstAnswerIsInvalid() {
        whenModelAnswers(response(INVALID_ANSWER), response(VALID_ANSWER));

        var placement = advisor.advise(request);

        assertThat(placement.description()).isEqualTo("A juice.");
        verifyModelCalls(2);
    }

    @Test
    void advise_shouldRetryOnce_whenModelReturnsNoText() {
        whenModelAnswers(GenerateContentResponse.builder().build(), response(VALID_ANSWER));

        advisor.advise(request);

        verifyModelCalls(2);
    }

    @Test
    void advise_shouldThrowAfterTwoAttempts_whenModelKeepsFailing() {
        when(models.generateContent(eq(AiTestFixtures.MODEL), anyList(), any(GenerateContentConfig.class)))
                .thenThrow(new GenAiIOException("boom"));

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("2 attempt");
        verifyModelCalls(2);
    }

    @Test
    void advise_shouldThrowAfterTwoAttempts_whenModelKeepsAnsweringInvalidly() {
        whenModelAnswers(response(INVALID_ANSWER));

        assertThatThrownBy(() -> advisor.advise(request)).isInstanceOf(ProductPlacementException.class);
        verifyModelCalls(2);
    }

    @Test
    void advise_shouldFailWithoutCallingModel_whenCircuitBreakerOpen() {
        circuitBreaker.transitionToOpenState();

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        verify(models, never()).generateContent(any(String.class), anyList(), any(GenerateContentConfig.class));
    }

    @ParameterizedTest
    @MethodSource("failedAttempts")
    void advise_shouldCountEveryFailedAttemptInCircuitBreaker_whenModelFails(
            UnaryOperator<OngoingStubbing<GenerateContentResponse>> modelOutcome, int expectedAttempts) {
        modelOutcome.apply(
                when(models.generateContent(eq(AiTestFixtures.MODEL), anyList(), any(GenerateContentConfig.class))));

        assertThatThrownBy(() -> advisor.advise(request)).isInstanceOf(ProductPlacementException.class);

        assertThat(circuitBreaker.getMetrics().getNumberOfFailedCalls()).isEqualTo(expectedAttempts);
    }

    @Test
    void advise_shouldNotLeakApiErrorMessage_whenSdkRejectsCall() {
        var apiError = new ApiException(403, "PERMISSION_DENIED", "denied for project " + SECRET);
        when(models.generateContent(eq(AiTestFixtures.MODEL), anyList(), any(GenerateContentConfig.class)))
                .thenThrow(apiError);

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("403")
                .hasMessageNotContaining(SECRET)
                .hasMessageNotContaining("denied");
    }

    @Test
    void advise_shouldNotLeakSdkIoMessage_whenTransportFails() {
        when(models.generateContent(eq(AiTestFixtures.MODEL), anyList(), any(GenerateContentConfig.class)))
                .thenThrow(new GenAiIOException("failed for " + SECRET));

        var failure = catchThrowableOfType(ProductPlacementException.class, () -> advisor.advise(request));

        assertThat(causeChain(failure))
                .isNotEmpty()
                .extracting(Throwable::getMessage)
                .allSatisfy(message -> assertThat(message).doesNotContain(SECRET));
    }

    @Test
    void advise_shouldAttachNoCause_whenTransportFails() {
        whenModelFails(new GenAiIOException("failed for " + SECRET));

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
    void advise_shouldNotLeakProjectIdOrCredentialPath_whenModelClientUnavailable(RuntimeException failure) {
        when(provider.getObject()).thenThrow(failure);

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining(AiTestFixtures.MODEL)
                .hasMessageNotContaining(AiTestFixtures.properties().projectId())
                .hasMessageNotContaining(FAKE_PROJECT_ID)
                .hasMessageNotContaining(CREDENTIAL_PATH);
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
        when(models.generateContent(eq(AiTestFixtures.MODEL), anyList(), any(GenerateContentConfig.class)))
                .thenThrow(apiError(code))
                .thenReturn(response(VALID_ANSWER));

        var placement = advisor.advise(request);

        assertThat(placement.storefrontName()).isEqualTo("Orange juice");
        verifyModelCalls(2);
    }

    @ParameterizedTest
    @MethodSource("transientApiErrorCodes")
    void advise_shouldThrowAfterTwoAttempts_whenTransientApiErrorPersists(int code) {
        whenModelFails(apiError(code));

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("2 attempt");
        verifyModelCalls(2);
    }

    @ParameterizedTest
    @MethodSource("clientApiErrorCodes")
    void advise_shouldFailAfterOneAttempt_whenApiErrorIsClientError(int code) {
        whenModelFails(apiError(code));

        assertThatThrownBy(() -> advisor.advise(request))
                .isInstanceOf(ProductPlacementException.class)
                .hasMessageContaining("1 attempt")
                .hasMessageContaining(String.valueOf(code));
        verifyModelCalls(1);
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
    void advise_shouldNameOnlyFailureClass_whenGenerationConfigFails() {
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
    void advise_shouldBuildConfigOnceWithoutCallingModel_whenGenerationConfigFails() {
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
                Named.of("missing project id", new BeanCreationException("geminiClient",
                        "storefront.ai.project-id is not set for " + FAKE_PROJECT_ID)),
                Named.of("credentials problem", new BeanCreationException("geminiClient",
                        "cannot read credentials " + CREDENTIAL_PATH + " for " + FAKE_PROJECT_ID,
                        new IllegalStateException("credentials " + CREDENTIAL_PATH))));
    }

    private static Stream<Integer> transientApiErrorCodes() {
        return Stream.of(429, 500, 503);
    }

    private static Stream<Integer> clientApiErrorCodes() {
        return Stream.of(400, 401, 403, 404);
    }

    private static Stream<Arguments> failedAttempts() {
        return Stream.of(
                arguments(outcome("server error", stub -> stub.thenThrow(apiError(500))), 2),
                arguments(outcome("rate limited", stub -> stub.thenThrow(apiError(429))), 2),
                arguments(outcome("client error", stub -> stub.thenThrow(apiError(400))), 1),
                arguments(outcome("transport failure", stub -> stub.thenThrow(new GenAiIOException("boom"))), 2),
                arguments(outcome("invalid answer", stub -> stub.thenReturn(response(INVALID_ANSWER))), 2));
    }

    private static Named<UnaryOperator<OngoingStubbing<GenerateContentResponse>>> outcome(String name,
            UnaryOperator<OngoingStubbing<GenerateContentResponse>> stubbing) {
        return Named.of(name, stubbing);
    }

    private static List<Throwable> causeChain(Throwable failure) {
        return Stream.iterate(failure, Objects::nonNull, Throwable::getCause).toList();
    }

    private static ApiException apiError(int code) {
        return new ApiException(code, "STATUS_" + code, "rejected for project " + SECRET);
    }

    private void whenModelFails(RuntimeException failure) {
        when(models.generateContent(eq(AiTestFixtures.MODEL), anyList(), any(GenerateContentConfig.class)))
                .thenThrow(failure);
    }

    private GeminiProductPlacementAdvisor advisorWith(PlacementPromptBuilder promptBuilder,
            PlacementSchemaFactory schemaFactory) {
        return new GeminiProductPlacementAdvisor(
                provider,
                properties,
                promptBuilder,
                schemaFactory,
                new PlacementAnswerValidator(),
                circuitBreaker,
                GeminiResilienceFixtures.productionRetry(properties));
    }

    @SuppressWarnings("unchecked")
    private ObjectProvider<Models> mockProvider() {
        ObjectProvider<Models> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(models);
        return provider;
    }

    private void whenModelAnswers(GenerateContentResponse first, GenerateContentResponse... rest) {
        when(models.generateContent(eq(AiTestFixtures.MODEL), anyList(), any(GenerateContentConfig.class)))
                .thenReturn(first, rest);
    }

    private void verifyModelCalls(int times) {
        verify(models, times(times)).generateContent(any(String.class), anyList(), any(GenerateContentConfig.class));
    }

    private static GenerateContentResponse response(String text) {
        var content = Content.builder().parts(Part.fromText(text)).build();
        return GenerateContentResponse.builder()
                .candidates(Candidate.builder().content(content).build())
                .build();
    }
}
