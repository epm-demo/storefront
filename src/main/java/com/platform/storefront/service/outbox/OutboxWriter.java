package com.platform.storefront.service.outbox;

import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.service.payload.EventEnvelope;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class OutboxWriter {

    private static final int PAYLOAD_VERSION = 1;

    private final JsonMapper jsonMapper;
    private final Clock clock;

    public OutboxItem envelope(String eventType, Object payload) {
        var now = clock.instant();
        var envelope = new EventEnvelope<>(UUID.randomUUID(), eventType, PAYLOAD_VERSION, now, payload);
        return new OutboxItem(UUID.randomUUID().toString(), eventType, jsonMapper.writeValueAsString(envelope), now);
    }
}
