package com.platform.storefront.service.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.fixture.TestTracing;
import com.platform.storefront.service.outbox.OutboxWriter;
import com.platform.storefront.tracing.CurrentTraceparent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ClientLoginLinkedEventsTest {

    private static final String CLIENT_ID = "3b2f6c1e-8d4a-4e7b-9c05-1a6e2d8f4b37";
    private static final String SUBJECT_ID = "6a1f0c3e-5b7d-4e92-a8c4-0d2e6f8b1a35";

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final TestTracing tracing = new TestTracing();
    private final ClientLoginLinkedEvents events = new ClientLoginLinkedEvents(new OutboxWriter(jsonMapper,
            Clock.fixed(Instant.parse("2026-12-16T10:00:00Z"), ZoneOffset.UTC),
            new CurrentTraceparent(tracing.tracer(), tracing.propagator())));

    @Test
    void outboxItem_shouldCarryClientAndSubject_whenCreated() {
        var item = events.outboxItem(CLIENT_ID, SUBJECT_ID);

        var envelope = jsonMapper.readTree(item.getEnvelope());
        assertThat(item.getEventType()).isEqualTo("ClientLoginLinked");
        assertThat(envelope.get("eventType").asString()).isEqualTo("ClientLoginLinked");
        assertThat(envelope.get("payload").get("clientId").asString()).isEqualTo(CLIENT_ID);
        assertThat(envelope.get("payload").get("subjectId").asString()).isEqualTo(SUBJECT_ID);
    }

    @Test
    void outboxItem_shouldKeepEventId_whenSamePairRepeats() {
        var first = jsonMapper.readTree(events.outboxItem(CLIENT_ID, SUBJECT_ID).getEnvelope());
        var second = jsonMapper.readTree(events.outboxItem(CLIENT_ID, SUBJECT_ID).getEnvelope());

        assertThat(first.get("eventId").asString()).isEqualTo(second.get("eventId").asString());
    }

    @Test
    void outboxItem_shouldChangeEventId_whenSubjectDiffers() {
        var first = jsonMapper.readTree(events.outboxItem(CLIENT_ID, SUBJECT_ID).getEnvelope());
        var other = jsonMapper.readTree(events.outboxItem(CLIENT_ID, "another-subject").getEnvelope());

        assertThat(first.get("eventId").asString()).isNotEqualTo(other.get("eventId").asString());
    }
}
