package com.platform.storefront.service.client;

import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.service.outbox.NameBasedUuid;
import com.platform.storefront.service.outbox.OutboxWriter;
import com.platform.storefront.service.payload.ClientLoginLinkedPayload;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ClientLoginLinkedEvents {

    private static final UUID EVENT_ID_NAMESPACE = UUID.fromString("6f1d2c8a-3b5e-4a79-8c04-9e7b1d5a2f63");

    private final OutboxWriter outboxWriter;

    public OutboxItem outboxItem(String clientId, String subjectId) {
        var eventId = NameBasedUuid.v5(EVENT_ID_NAMESPACE, clientId + ":" + subjectId);
        return outboxWriter.envelope(eventId, ClientLoginLinkedPayload.EVENT_TYPE,
                new ClientLoginLinkedPayload(clientId, subjectId));
    }
}
