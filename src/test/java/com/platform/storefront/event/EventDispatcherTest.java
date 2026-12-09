package com.platform.storefront.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.storefront.service.payload.ClientChangedPayload;
import com.platform.storefront.service.payload.OrderAcceptedPayload;
import com.platform.storefront.service.payload.OrderRejectedPayload;
import com.platform.storefront.service.payload.ProductChangedPayload;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class EventDispatcherTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final UUID CLIENT_ID = UUID.fromString("3b2f6c1e-8d4a-4e7b-9c05-1a6e2d8f4b37");
    private static final UUID PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");
    private static final String SOURCE_ORDER_ID = "SO-2026-0042";
    private static final String EMAIL = "buyer@example.com";
    private static final UUID PRODUCT_ID = UUID.fromString("5d8c2e41-7a3f-4b69-8e12-6c4f9a0b3d57");
    private static final UUID UNIT_ID = UUID.fromString("a7e4b1c9-2d5f-4386-9b0a-8f1c3e6d2a94");
    private static final UUID CATEGORY_ID = UUID.fromString("c2f9a6d3-1e8b-4a57-b4c0-7d3e5f1a9b26");
    private static final UUID ORDER_ID = UUID.fromString("e6b3d8f1-4c2a-4795-a1e8-2b9f7c5d3a60");
    private static final String UNIT = """
            {"unitId": "%s", "name": "Bottle", "coefficient": "1", "base": true}""".formatted(UNIT_ID);
    private static final String PRICE = """
            {"priceTypeId": "%s", "price": "2.50", "defaultPriceType": true}""".formatted(PRICE_TYPE_ID);
    private static final String VERSION_FIELD = "\"productVersion\": 3, ";

    private static ValidatorFactory validatorFactory;

    private RecordingHandler<ClientChangedPayload> clientHandler;
    private RecordingHandler<OrderRejectedPayload> rejectionHandler;
    private RecordingHandler<ProductChangedPayload> productHandler;
    private RecordingHandler<OrderAcceptedPayload> acceptanceHandler;
    private EventDispatcher dispatcher;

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
        clientHandler = new RecordingHandler<>(ClientChangedPayload.EVENT_TYPE, ClientChangedPayload.class);
        rejectionHandler = new RecordingHandler<>(OrderRejectedPayload.EVENT_TYPE, OrderRejectedPayload.class);
        productHandler = new RecordingHandler<>(ProductChangedPayload.EVENT_TYPE, ProductChangedPayload.class);
        acceptanceHandler = new RecordingHandler<>(OrderAcceptedPayload.EVENT_TYPE, OrderAcceptedPayload.class);
        dispatcher = new EventDispatcher(JSON, validator(),
                List.of(clientHandler, rejectionHandler, productHandler, acceptanceHandler));
    }

    @Test
    void dispatch_shouldRouteToHandler_whenEventKnown() {
        dispatcher.dispatch(envelope(ClientChangedPayload.EVENT_TYPE, 1, clientPayload(EMAIL)));

        assertThat(clientHandler.handled)
                .containsExactly(new ClientChangedPayload(CLIENT_ID, "Corner Shop", EMAIL, PRICE_TYPE_ID));
    }

    @Test
    void dispatch_shouldNotInvokeOtherHandlers_whenEventKnown() {
        dispatcher.dispatch(envelope(ClientChangedPayload.EVENT_TYPE, 1, clientPayload(EMAIL)));

        assertThat(rejectionHandler.handled).isEmpty();
    }

    @Test
    void dispatch_shouldIgnoreFieldsOutsideContract_whenPayloadHasExtraFields() {
        var payload = """
                {"orderId": "%s", "sourceOrderId": "%s", "clientId": "%s", "reason": "Out of range"}"""
                .formatted(UUID.randomUUID(), SOURCE_ORDER_ID, CLIENT_ID);

        dispatcher.dispatch(envelope(OrderRejectedPayload.EVENT_TYPE, 1, payload));

        assertThat(rejectionHandler.handled)
                .containsExactly(new OrderRejectedPayload(SOURCE_ORDER_ID, CLIENT_ID, "Out of range"));
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenEventTypeUnknown() {
        var body = envelope("PriceListChanged", 1, clientPayload(EMAIL));

        assertRejected(body, "Unknown event type");
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenEventTypeMissing() {
        var body = """
                {"eventId": "%s", "version": 1, "payload": %s}""".formatted(UUID.randomUUID(), clientPayload(EMAIL));

        assertRejected(body, "Unknown event type");
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenVersionUnsupported() {
        var body = envelope(ClientChangedPayload.EVENT_TYPE, 2, clientPayload(EMAIL));

        assertRejected(body, "Unsupported event version");
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenBodyIsNotJson() {
        assertThatThrownBy(() -> dispatcher.dispatch("not an event"))
                .isInstanceOf(UnprocessableEventException.class)
                .hasMessage("Message body is not a valid event envelope")
                .hasCauseInstanceOf(JacksonException.class);
        assertNothingHandled();
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenPayloadMissing() {
        var body = """
                {"eventId": "%s", "eventType": "ClientChanged", "version": 1}""".formatted(UUID.randomUUID());

        assertRejected(body, "Event has no payload");
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenPayloadIsJsonNull() {
        var body = envelope(ClientChangedPayload.EVENT_TYPE, 1, "null");

        assertRejected(body, "Event has no payload");
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenPayloadDoesNotMatchContract() {
        var payload = """
                {"clientId": "not-a-uuid", "name": "Corner Shop", "email": "%s", "priceTypeId": "%s"}"""
                .formatted(EMAIL, PRICE_TYPE_ID);

        assertThatThrownBy(() -> dispatcher.dispatch(envelope(ClientChangedPayload.EVENT_TYPE, 1, payload)))
                .isInstanceOf(UnprocessableEventException.class)
                .hasMessage("ClientChanged payload does not match the contract")
                .hasCauseInstanceOf(JacksonException.class);
        assertNothingHandled();
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenPayloadViolatesConstraints() {
        var body = envelope(ClientChangedPayload.EVENT_TYPE, 1, clientPayload("not-an-email"));

        assertThatThrownBy(() -> dispatcher.dispatch(body))
                .isInstanceOf(UnprocessableEventException.class)
                .hasMessageStartingWith("Invalid ClientChanged payload: email ");
        assertNothingHandled();
    }

    @Test
    void dispatch_shouldListEveryViolation_whenPayloadHasSeveralInvalidFields() {
        var payload = """
                {"clientId": "%s", "name": " ", "email": "%s"}""".formatted(CLIENT_ID, EMAIL);

        assertThatThrownBy(() -> dispatcher.dispatch(envelope(ClientChangedPayload.EVENT_TYPE, 1, payload)))
                .isInstanceOf(UnprocessableEventException.class)
                .hasMessageContainingAll("name ", "priceTypeId ");
    }

    @Test
    void dispatch_shouldRouteProductChange_whenPayloadComplete() {
        dispatcher.dispatch(envelope(ProductChangedPayload.EVENT_TYPE, 1, productPayload(VERSION_FIELD, UNIT, PRICE)));

        assertThat(productHandler.handled)
                .singleElement()
                .satisfies(product -> {
                    assertThat(product.productVersion()).isEqualTo(3L);
                    assertThat(product.units()).extracting(ProductChangedPayload.Unit::base).containsExactly(true);
                    assertThat(product.prices())
                            .extracting(ProductChangedPayload.Price::defaultPriceType)
                            .containsExactly(true);
                });
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenProductVersionMissing() {
        var body = envelope(ProductChangedPayload.EVENT_TYPE, 1, productPayload("", UNIT, PRICE));

        assertRejectedWithMessageStart(body, "Invalid ProductChanged payload: productVersion ");
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenUnitBaseFlagMissing() {
        var unit = """
                {"unitId": "%s", "name": "Bottle", "coefficient": "1"}""".formatted(UNIT_ID);
        var body = envelope(ProductChangedPayload.EVENT_TYPE, 1, productPayload(VERSION_FIELD, unit, PRICE));

        assertRejectedWithMessageStart(body, "Invalid ProductChanged payload: units[0].base ");
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenPriceDefaultFlagMissing() {
        var price = """
                {"priceTypeId": "%s", "price": "2.50"}""".formatted(PRICE_TYPE_ID);
        var body = envelope(ProductChangedPayload.EVENT_TYPE, 1, productPayload(VERSION_FIELD, UNIT, price));

        assertRejectedWithMessageStart(body, "Invalid ProductChanged payload: prices[0].defaultPriceType ");
    }

    @Test
    void dispatch_shouldThrowUnprocessable_whenOrderAcceptedHasNoLines() {
        var payload = """
                {"orderId": "%s", "sourceOrderId": "%s", "clientId": "%s", "lines": []}"""
                .formatted(ORDER_ID, SOURCE_ORDER_ID, CLIENT_ID);

        assertThatThrownBy(() -> dispatcher.dispatch(envelope(OrderAcceptedPayload.EVENT_TYPE, 1, payload)))
                .isInstanceOf(UnprocessableEventException.class)
                .hasMessageStartingWith("Invalid OrderAccepted payload: lines ");
        assertNothingHandled();
    }

    @Test
    void constructor_shouldFail_whenTwoHandlersShareEventType() {
        var duplicate = new RecordingHandler<>(ClientChangedPayload.EVENT_TYPE, ClientChangedPayload.class);
        var handlers = List.<EventHandler<?>>of(clientHandler, duplicate);

        assertThatThrownBy(() -> new EventDispatcher(JSON, validator(), handlers))
                .isInstanceOf(IllegalStateException.class);
    }

    private void assertRejected(String body, String expectedMessage) {
        assertThatThrownBy(() -> dispatcher.dispatch(body))
                .isInstanceOf(UnprocessableEventException.class)
                .hasMessage(expectedMessage);
        assertNothingHandled();
    }

    private void assertRejectedWithMessageStart(String body, String expectedMessageStart) {
        assertThatThrownBy(() -> dispatcher.dispatch(body))
                .isInstanceOf(UnprocessableEventException.class)
                .hasMessageStartingWith(expectedMessageStart);
        assertNothingHandled();
    }

    private void assertNothingHandled() {
        assertThat(clientHandler.handled).isEmpty();
        assertThat(rejectionHandler.handled).isEmpty();
        assertThat(productHandler.handled).isEmpty();
        assertThat(acceptanceHandler.handled).isEmpty();
    }

    private static Validator validator() {
        return validatorFactory.getValidator();
    }

    private static String envelope(String eventType, int version, String payloadJson) {
        return """
                {"eventId": "%s", "eventType": "%s", "version": %d, "occurredAt": "2026-12-07T09:15:30Z",
                 "payload": %s}""".formatted(UUID.randomUUID(), eventType, version, payloadJson);
    }

    private static String clientPayload(String email) {
        return """
                {"clientId": "%s", "name": "Corner Shop", "email": "%s", "priceTypeId": "%s"}"""
                .formatted(CLIENT_ID, email, PRICE_TYPE_ID);
    }

    private static String productPayload(String versionField, String unit, String price) {
        return """
                {"productId": "%s", "externalId": "SKU-0042", "categoryId": "%s", "categoryName": "Drinks",
                 "name": "Orange juice", %s"units": [%s], "prices": [%s]}"""
                .formatted(PRODUCT_ID, CATEGORY_ID, versionField, unit, price);
    }

    private static final class RecordingHandler<T> implements EventHandler<T> {

        private final String eventType;
        private final Class<T> payloadType;
        private final List<T> handled = new ArrayList<>();

        private RecordingHandler(String eventType, Class<T> payloadType) {
            this.eventType = eventType;
            this.payloadType = payloadType;
        }

        @Override
        public String eventType() {
            return eventType;
        }

        @Override
        public Class<T> payloadType() {
            return payloadType;
        }

        @Override
        public void handle(T payload) {
            handled.add(payload);
        }
    }
}
