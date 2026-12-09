package com.platform.storefront.event.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty("storefront.outbox.enabled")
@RequiredArgsConstructor
public class OutboxPublishScheduler {

    private static final int MAX_BATCHES_PER_RUN = 10;

    private final OutboxPublisher publisher;

    @Scheduled(fixedDelayString = "${storefront.outbox.poll-interval}")
    public void publishPendingEvents() {
        var batches = 0;
        while (batches < MAX_BATCHES_PER_RUN && publisher.publishNextBatch()) {
            batches++;
        }
    }
}
