package com.platform.storefront.event.outbox;

import static com.platform.storefront.support.ItemFixtures.outbox;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.config.OutboxProperties;
import com.platform.storefront.config.messaging.SnsTopic;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.repositories.OutboxRepository;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.MessageBus;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.SnsException;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.json.JsonMapper;

class OutboxPublisherIT extends IntegrationTest {

    private static final String REPORT_REQUESTED = "ReportRequested";
    private static final String TRACEPARENT = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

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

    @Autowired
    private Clock clock;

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
        var publisherWithoutTopic = new OutboxPublisher(outboxRepository, snsClient, missingTopic, properties, clock);

        publisherWithoutTopic.publishNextBatch();

        assertThat(tables.items(DynamoDbTables.OUTBOX))
                .singleElement()
                .satisfies(stored -> assertThat(stored.get("outboxId").s()).isEqualTo(item.getOutboxId()));
    }

    @Test
    void publishNextBatch_shouldMarkRejectedItemFailedAndPublishRest_whenTopicRejectsItPermanently() {
        outboxRepository.save(outbox(REPORT_REQUESTED));
        outboxRepository.save(outbox(REPORT_REQUESTED));
        var publisherWithRejection = new OutboxPublisher(outboxRepository, rejectingFirstPublish(),
                new SnsTopic(bus.topicArn()), properties, clock);

        publisherWithRejection.publishNextBatch();

        assertThat(awaitMessages(MessageBus.REPORT_QUEUE)).hasSize(1);
        assertThat(tables.items(DynamoDbTables.OUTBOX))
                .singleElement()
                .satisfies(failed -> assertThat(failed)
                        .containsKeys("failedAt", "failureReason"));
    }

    @Test
    void publishNextBatch_shouldNotPickFailedItemAgain_whenItWasRejectedPermanently() {
        outboxRepository.save(outbox(REPORT_REQUESTED));
        var publisherWithRejection = new OutboxPublisher(outboxRepository, rejectingFirstPublish(),
                new SnsTopic(bus.topicArn()), properties, clock);
        publisherWithRejection.publishNextBatch();

        var hasMore = publisher.publishNextBatch();

        assertThat(hasMore).isFalse();
        assertThat(outboxRepository.findDueBatch(Instant.now(), properties.batchSize())).isEmpty();
        assertThat(tables.items(DynamoDbTables.OUTBOX)).hasSize(1);
        assertThat(bus.receiveAll(MessageBus.REPORT_QUEUE)).isEmpty();
    }

    @Test
    void publishNextBatch_shouldSendStoredTraceparentOnEveryAttempt_whenRetryDeferredInTable() {
        var item = outbox(REPORT_REQUESTED);
        item.setTraceparent(TRACEPARENT);
        outboxRepository.save(item);
        var failingOnce = failingFirstPublish();
        new OutboxPublisher(outboxRepository, failingOnce, new SnsTopic(bus.topicArn()), properties, clock)
                .publishNextBatch();
        var afterBackoff = Clock.offset(clock, properties.retry().maxDelay().multipliedBy(2));

        new OutboxPublisher(outboxRepository, failingOnce, new SnsTopic(bus.topicArn()), properties, afterBackoff)
                .publishNextBatch();

        var captor = ArgumentCaptor.forClass(PublishRequest.class);
        verify(failingOnce, times(2)).publish(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(request -> request.messageAttributes().get("traceparent").stringValue())
                .containsExactly(TRACEPARENT, TRACEPARENT);
    }

    @Test
    void publishNextBatch_shouldDeliverSameEventId_whenFirstPublishFailedAndItemWasRetried() {
        var eventId = UUID.randomUUID().toString();
        var item = new OutboxItem(UUID.randomUUID().toString(), REPORT_REQUESTED,
                "{\"eventId\":\"" + eventId + "\",\"eventType\":\"" + REPORT_REQUESTED + "\"}",
                Instant.parse("2026-01-15T10:00:00Z"));
        outboxRepository.save(item);
        var failingOnce = failingFirstPublish();
        new OutboxPublisher(outboxRepository, failingOnce, new SnsTopic(bus.topicArn()), properties, clock)
                .publishNextBatch();
        var afterBackoff = Clock.offset(clock, properties.retry().maxDelay().multipliedBy(2));

        new OutboxPublisher(outboxRepository, failingOnce, new SnsTopic(bus.topicArn()), properties, afterBackoff)
                .publishNextBatch();

        assertThat(awaitMessages(MessageBus.REPORT_QUEUE))
                .singleElement()
                .satisfies(message -> assertThat(
                        JsonMapper.builder().build().readTree(message.body()).get("eventId").asString())
                        .isEqualTo(eventId));
    }

    @Test
    void publishNextBatch_shouldDeliverTraceparentAttribute_whenStored() {
        var item = outbox(REPORT_REQUESTED);
        item.setTraceparent(TRACEPARENT);
        outboxRepository.save(item);

        publisher.publishNextBatch();

        assertThat(awaitMessages(MessageBus.REPORT_QUEUE))
                .singleElement()
                .satisfies(message -> assertThat(message.messageAttributes().get("traceparent").stringValue())
                        .isEqualTo(TRACEPARENT));
    }

    @Test
    void publishNextBatch_shouldDeliverWithoutTraceparentAttribute_whenNotStored() {
        outboxRepository.save(outbox(REPORT_REQUESTED));

        publisher.publishNextBatch();

        assertThat(awaitMessages(MessageBus.REPORT_QUEUE))
                .singleElement()
                .satisfies(message -> assertThat(message.messageAttributes()).doesNotContainKey("traceparent"));
    }

    private SnsClient failingFirstPublish() {
        var failing = mock(SnsClient.class);
        when(failing.publish(any(PublishRequest.class)))
                .thenThrow(SdkClientException.create("sns down"))
                .thenAnswer(invocation -> snsClient.publish(invocation.<PublishRequest>getArgument(0)));
        return failing;
    }

    private SnsClient rejectingFirstPublish() {
        var rejection = SnsException.builder()
                .statusCode(400)
                .message("Message too long")
                .awsErrorDetails(AwsErrorDetails.builder()
                        .errorCode("InvalidParameter")
                        .errorMessage("Message too long")
                        .build())
                .build();
        var rejecting = mock(SnsClient.class);
        when(rejecting.publish(any(PublishRequest.class)))
                .thenThrow(rejection)
                .thenAnswer(invocation -> snsClient.publish(invocation.<PublishRequest>getArgument(0)));
        return rejecting;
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
