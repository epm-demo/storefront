package com.platform.storefront.event;

import static com.platform.storefront.support.SupplierEvents.CLIENT_CHANGED;
import static com.platform.storefront.support.SupplierEvents.PRODUCT_CHANGED;
import static com.platform.storefront.support.SupplierEvents.clientChanged;
import static com.platform.storefront.support.SupplierEvents.envelope;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.MessageBus;
import com.platform.storefront.support.SupplierEvents.ProductChange;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.sqs.model.Message;

class StorefrontQueueListenerIT extends IntegrationTest {

    private static final int UNSUPPORTED_VERSION = 2;

    @Test
    void onMessage_shouldLeaveMessageForDeadLetterQueue_whenBodyIsNotJson() {
        var body = "not an event envelope";

        bus.send(MessageBus.STOREFRONT_QUEUE, body);

        assertThat(awaitDeadLettered()).extracting(Message::body).containsExactly(body);
    }

    @Test
    void onMessage_shouldLeaveMessageForDeadLetterQueue_whenEventTypeUnknown() {
        var body = jsonMapper.writeValueAsString(envelope("PriceListChanged", ProductChange
                .newProduct(UUID.randomUUID().toString())
                .payload()));

        bus.send(MessageBus.STOREFRONT_QUEUE, body);

        assertThat(awaitDeadLettered()).extracting(Message::body).containsExactly(body);
    }

    @Test
    void onMessage_shouldLeaveMessageForDeadLetterQueue_whenVersionUnsupported() {
        var change = ProductChange.newProduct(UUID.randomUUID().toString());

        var body = publishEvent(envelope(PRODUCT_CHANGED, UNSUPPORTED_VERSION, change.payload()));

        assertThat(awaitDeadLettered()).extracting(Message::body).containsExactly(body);
        verify(placementAdvisor, never()).advise(any());
        assertThat(tables.items(DynamoDbTables.PRODUCTS)).isEmpty();
    }

    @Test
    void onMessage_shouldLeaveMessageForDeadLetterQueue_whenPayloadViolatesContract() {
        var invalidClient = clientChanged(UUID.randomUUID().toString(), "Corner store", "not-an-email");

        var body = publishEvent(envelope(CLIENT_CHANGED, invalidClient));

        assertThat(awaitDeadLettered()).extracting(Message::body).containsExactly(body);
        assertThat(cognito.allUsers()).isEmpty();
        assertThat(tables.items(DynamoDbTables.CLIENTS)).isEmpty();
    }
}
