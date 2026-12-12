package com.platform.storefront.service.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.service.payload.ReportRequestedPayload;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OutboxWriterTest {

    private static final Instant NOW = Instant.parse("2026-03-10T09:30:00Z");

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final OutboxWriter writer = new OutboxWriter(jsonMapper, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void envelope_shouldWrapPayloadInEnvelope_whenPayloadGiven() {
        var payload = new ReportRequestedPayload(UUID.randomUUID(), UUID.randomUUID(), "sales-by-product",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31));

        var item = writer.envelope(ReportRequestedPayload.EVENT_TYPE, payload);

        var json = jsonMapper.readTree(item.getEnvelope());
        assertThat(json.get("eventType").asString()).isEqualTo("ReportRequested");
        assertThat(json.get("version").asInt()).isEqualTo(1);
        assertThat(UUID.fromString(json.get("eventId").asString())).isNotNull();
        assertThat(json.get("payload").get("requestId").asString()).isEqualTo(payload.requestId().toString());
        assertThat(json.get("payload").get("clientId").asString()).isEqualTo(payload.clientId().toString());
        assertThat(json.get("payload").get("reportType").asString()).isEqualTo("sales-by-product");
        assertThat(json.get("payload").get("from").asString()).isEqualTo("2026-01-01");
        assertThat(json.get("payload").get("to").asString()).isEqualTo("2026-01-31");
    }

    @Test
    void envelope_shouldStampEventTypeAndClockTime_whenCreated() {
        var item = writer.envelope("OrderPlaced", "payload");

        assertThat(item.getEventType()).isEqualTo("OrderPlaced");
        assertThat(item.getCreatedAt()).isEqualTo(NOW);
        assertThat(UUID.fromString(item.getOutboxId())).isNotNull();
    }

    @Test
    void envelope_shouldGenerateDistinctIds_whenCalledTwice() {
        var first = writer.envelope("OrderPlaced", "a");
        var second = writer.envelope("OrderPlaced", "a");

        assertThat(first.getOutboxId()).isNotEqualTo(second.getOutboxId());
        assertThat(first.getEnvelope()).isNotEqualTo(second.getEnvelope());
    }
}
