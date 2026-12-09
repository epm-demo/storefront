package com.platform.storefront.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.service.payload.ClientChangedPayload;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class StorefrontQueueListenerTest {

    private static final String BODY = "{\"eventType\":\"ClientChanged\"}";
    private static final String EMAIL = "jane.doe@example.com";
    private static final String MALFORMED_ID = "CL-0042-not-a-uuid";
    private static final String NAME = "Corner Shop Petrovsky";
    private static final String UNKNOWN_EVENT_TYPE = "LoyaltyPointsGranted7Q4Z";
    private static final int UNSUPPORTED_VERSION = 48271;
    private static final String EVENT_ID = "d41f7a2c-9b3e-4c85-a6d0-5e2b8f1c7a93";

    private static final String CLIENT_ID = "3b2f6c1e-8d4a-4e7b-9c05-1a6e2d8f4b37";
    private static final String PRICE_TYPE_ID = "9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88";

    private static ValidatorFactory validatorFactory;

    @Mock
    private EventDispatcher dispatcher;

    private StorefrontQueueListener listener;

    @BeforeAll
    static void startValidation() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
    }

    @AfterAll
    static void stopValidation() {
        validatorFactory.close();
    }

    @BeforeEach
    void setUp() {
        listener = new StorefrontQueueListener(dispatcher);
    }

    @Test
    void onMessage_shouldDispatchBody_whenMessageArrives() {
        listener.onMessage(BODY);

        verify(dispatcher).dispatch(BODY);
    }

    @Test
    void onMessage_shouldRethrow_whenHandlingFails() {
        var failure = new IllegalStateException("table unavailable");
        doThrow(failure).when(dispatcher).dispatch(BODY);

        assertThatThrownBy(() -> listener.onMessage(BODY)).isSameAs(failure);
    }

    @Test
    void onMessage_shouldRethrow_whenEventUnprocessable() {
        var failure = new UnprocessableEventException("Unknown event type");
        doThrow(failure).when(dispatcher).dispatch(BODY);

        assertThatThrownBy(() -> listener.onMessage(BODY)).isSameAs(failure);
    }

    @Test
    void onMessage_shouldRethrow_whenUnprocessableEventHasCause() {
        var failure = new UnprocessableEventException("Message body is not a valid event envelope",
                new IllegalArgumentException("unexpected token"));
        doThrow(failure).when(dispatcher).dispatch(BODY);

        assertThatThrownBy(() -> listener.onMessage(BODY)).isSameAs(failure);
    }

    @ParameterizedTest
    @MethodSource("unprocessableBodies")
    void onMessage_shouldLogUnprocessableWithoutPayloadValues_whenMessageRejected(String body,
            CapturedOutput output) {
        var realListener = listenerWithRealDispatcher();

        assertThatThrownBy(() -> realListener.onMessage(body)).isInstanceOf(UnprocessableEventException.class);

        assertThat(output.getAll())
                .contains(LogEvent.QUEUE_MESSAGE_UNPROCESSABLE.name())
                .doesNotContain(EMAIL, MALFORMED_ID, NAME, UNKNOWN_EVENT_TYPE, String.valueOf(UNSUPPORTED_VERSION),
                        EVENT_ID);
    }

    private static Stream<Named<String>> unprocessableBodies() {
        return Stream.of(
                Named.of("malformed id", envelope("""
                        {"clientId": "%s", "name": "%s", "email": "%s", "priceTypeId": "%s"}"""
                        .formatted(MALFORMED_ID, NAME, EMAIL, PRICE_TYPE_ID))),
                Named.of("constraint violation", envelope("""
                        {"clientId": "%s", "name": "%s", "email": "%s", "priceTypeId": "%s"}"""
                        .formatted(CLIENT_ID, NAME, "not-an-email " + EMAIL + " " + MALFORMED_ID, PRICE_TYPE_ID))),
                Named.of("broken json",
                        "{\"eventType\": \"ClientChanged\", \"payload\": {\"email\": \"%s\", \"clientId\": \"%s\""
                                .formatted(EMAIL, MALFORMED_ID)),
                Named.of("unknown event type", envelope(UNKNOWN_EVENT_TYPE, 1, clientPayload())),
                Named.of("unsupported version",
                        envelope(ClientChangedPayload.EVENT_TYPE, UNSUPPORTED_VERSION, clientPayload())),
                Named.of("missing payload", """
                        {"eventId": "%s", "eventType": "%s", "version": 1}"""
                        .formatted(EVENT_ID, ClientChangedPayload.EVENT_TYPE)));
    }

    private static String clientPayload() {
        return """
                {"clientId": "%s", "name": "%s", "email": "%s", "priceTypeId": "%s"}"""
                .formatted(CLIENT_ID, NAME, EMAIL, PRICE_TYPE_ID);
    }

    private static StorefrontQueueListener listenerWithRealDispatcher() {
        var handler = new IgnoringClientHandler();
        var realDispatcher = new EventDispatcher(JsonMapper.builder().build(), validatorFactory.getValidator(),
                List.of(handler));
        return new StorefrontQueueListener(realDispatcher);
    }

    private static String envelope(String payloadJson) {
        return envelope(ClientChangedPayload.EVENT_TYPE, 1, payloadJson);
    }

    private static String envelope(String eventType, int version, String payloadJson) {
        return """
                {"eventId": "%s", "eventType": "%s", "version": %d,
                 "occurredAt": "2026-12-07T09:15:30Z", "payload": %s}""".formatted(EVENT_ID, eventType, version,
                payloadJson);
    }

    private static final class IgnoringClientHandler implements EventHandler<ClientChangedPayload> {

        @Override
        public String eventType() {
            return ClientChangedPayload.EVENT_TYPE;
        }

        @Override
        public Class<ClientChangedPayload> payloadType() {
            return ClientChangedPayload.class;
        }

        @Override
        public void handle(ClientChangedPayload payload) {
            throw new IllegalStateException("A rejected message must not reach the handler");
        }
    }
}
