package com.platform.storefront.domain.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class OutboxItemTest {

    private static final Instant NOW = Instant.parse("2026-03-10T09:30:00Z");

    private final OutboxItem item = new OutboxItem("a", "OrderPlaced", "{}", Instant.EPOCH);

    @Test
    void isDueAt_shouldBeTrue_whenItemWasNeverDeferred() {
        assertThat(item.isDueAt(NOW)).isTrue();
    }

    @Test
    void isDueAt_shouldBeFalse_whenNextAttemptIsInFuture() {
        item.deferRetry(NOW.plusSeconds(5));

        assertThat(item.isDueAt(NOW)).isFalse();
    }

    @Test
    void isDueAt_shouldBeTrue_whenNextAttemptTimeHasCome() {
        item.deferRetry(NOW);

        assertThat(item.isDueAt(NOW)).isTrue();
    }

    @Test
    void deferRetry_shouldCountAttempt() {
        item.deferRetry(NOW);
        item.deferRetry(NOW);

        assertThat(item.getAttempts()).isEqualTo(2);
    }
}
