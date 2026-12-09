package com.platform.storefront.event.outbox;

import static com.platform.storefront.support.ItemFixtures.outbox;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.platform.storefront.config.OutboxProperties;
import com.platform.storefront.config.messaging.SnsTopic;
import com.platform.storefront.repositories.OutboxRepository;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.MessageBus;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sqs.model.Message;

class OutboxPublisherIT extends IntegrationTest {

    private static final String REPORT_REQUESTED = "ReportRequested";

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private OutboxPublishScheduler scheduler;

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private OutboxProperties properties;

    @Autowired
    private SnsClient snsClient;

    @Test
    void publishNextBatch_shouldSendWithEventTypeAttributeAndDelete_whenOutboxHasItems() {
        var item = outbox(REPORT_REQUESTED);
        outboxRepository.save(item);

        publisher.publishNextBatch();

        assertThat(awaitMessages(MessageBus.REPORT_QUEUE))
                .singleElement()
                .satisfies(message -> assertThat(List.of(
                        message.messageAttributes().get(MessageBus.EVENT_TYPE_ATTRIBUTE).stringValue(),
                        message.body()))
                        .containsExactly(REPORT_REQUESTED, item.getEnvelope()));
        assertThat(tables.items(DynamoDbTables.OUTBOX)).isEmpty();
    }

    @Test
    void publishNextBatch_shouldReportNoMoreWork_whenBatchNotFull() {
        outboxRepository.save(outbox(REPORT_REQUESTED));

        var hasMore = publisher.publishNextBatch();

        assertThat(hasMore).isFalse();
    }

    @Test
    void publishPendingEvents_shouldPublishEveryItem_whenOutboxExceedsOneBatch() {
        var itemCount = properties.batchSize() + 5;
        IntStream.range(0, itemCount).forEach(index -> outboxRepository.save(outbox(REPORT_REQUESTED)));

        scheduler.publishPendingEvents();

        assertThat(awaitAllMessages(MessageBus.REPORT_QUEUE, itemCount)).hasSize(itemCount);
        assertThat(tables.items(DynamoDbTables.OUTBOX)).isEmpty();
    }

    @Test
    void publishNextBatch_shouldKeepItem_whenTopicDoesNotExist() {
        var item = outbox(REPORT_REQUESTED);
        outboxRepository.save(item);
        var missingTopic = new SnsTopic(bus.topicArn() + "-missing");
        var publisherWithoutTopic = new OutboxPublisher(outboxRepository, snsClient, missingTopic, properties);

        publisherWithoutTopic.publishNextBatch();

        assertThat(tables.items(DynamoDbTables.OUTBOX))
                .singleElement()
                .satisfies(stored -> assertThat(stored.get("outboxId").s()).isEqualTo(item.getOutboxId()));
    }

    private List<Message> awaitAllMessages(String queueName, int expectedCount) {
        var received = new ArrayList<Message>();
        await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> {
                    received.addAll(bus.receiveAll(queueName));
                    return received.size() >= expectedCount;
                });
        return received;
    }
}
