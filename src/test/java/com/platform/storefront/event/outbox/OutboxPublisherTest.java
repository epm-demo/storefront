package com.platform.storefront.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.config.OutboxProperties;
import com.platform.storefront.config.messaging.SnsTopic;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.repositories.OutboxRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    private static final String TOPIC_ARN = "arn:aws:sns:local:000000000000:events";
    private static final int BATCH_SIZE = 2;

    @Mock
    private OutboxRepository outboxRepository;

    @Mock
    private SnsClient snsClient;

    private OutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        var properties = new OutboxProperties(true, Duration.ofSeconds(1), BATCH_SIZE);
        publisher = new OutboxPublisher(outboxRepository, snsClient, new SnsTopic(TOPIC_ARN), properties);
    }

    @Test
    void publishNextBatch_shouldPublishToTopicWithEventTypeAttribute_whenItemPending() {
        when(outboxRepository.findBatch(BATCH_SIZE)).thenReturn(List.of(item("a", "OrderPlaced")));

        publisher.publishNextBatch();

        var captor = ArgumentCaptor.forClass(PublishRequest.class);
        verify(snsClient).publish(captor.capture());
        var request = captor.getValue();
        assertThat(request.topicArn()).isEqualTo(TOPIC_ARN);
        assertThat(request.message()).isEqualTo("{\"a\":1}");
        assertThat(request.messageAttributes().get("eventType").stringValue()).isEqualTo("OrderPlaced");
        assertThat(request.messageAttributes().get("eventType").dataType()).isEqualTo("String");
    }

    @Test
    void publishNextBatch_shouldDeleteItem_whenPublished() {
        when(outboxRepository.findBatch(BATCH_SIZE)).thenReturn(List.of(item("a", "OrderPlaced")));

        publisher.publishNextBatch();

        verify(outboxRepository).delete("a");
    }

    @Test
    void publishNextBatch_shouldReturnTrue_whenFullBatchPublished() {
        when(outboxRepository.findBatch(BATCH_SIZE))
                .thenReturn(List.of(item("a", "OrderPlaced"), item("b", "ReportRequested")));

        assertThat(publisher.publishNextBatch()).isTrue();
    }

    @Test
    void publishNextBatch_shouldReturnFalse_whenBatchIsNotFull() {
        when(outboxRepository.findBatch(BATCH_SIZE)).thenReturn(List.of(item("a", "OrderPlaced")));

        assertThat(publisher.publishNextBatch()).isFalse();
    }

    @Test
    void publishNextBatch_shouldReturnFalseAndPublishNothing_whenOutboxEmpty() {
        when(outboxRepository.findBatch(BATCH_SIZE)).thenReturn(List.of());

        assertThat(publisher.publishNextBatch()).isFalse();
        verify(snsClient, never()).publish(any(PublishRequest.class));
        verify(outboxRepository, never()).delete(any());
    }

    @Test
    void publishNextBatch_shouldStopAtFirstFailure_whenPublishFails() {
        when(outboxRepository.findBatch(BATCH_SIZE))
                .thenReturn(List.of(item("a", "OrderPlaced"), item("b", "ReportRequested")));
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(SdkClientException.create("sns down"));

        var hasMore = publisher.publishNextBatch();

        verify(snsClient, times(1)).publish(any(PublishRequest.class));
        verify(outboxRepository, never()).delete(any());
        assertThat(hasMore).isFalse();
    }

    @Test
    void publishNextBatch_shouldLeaveLaterItemsUntouched_whenEarlierPublishFails() {
        when(outboxRepository.findBatch(BATCH_SIZE))
                .thenReturn(List.of(item("a", "OrderPlaced"), item("b", "ReportRequested")));
        when(snsClient.publish(any(PublishRequest.class)))
                .thenReturn(null)
                .thenThrow(SdkClientException.create("sns down"));

        var hasMore = publisher.publishNextBatch();

        verify(outboxRepository).delete("a");
        verify(outboxRepository, never()).delete("b");
        assertThat(hasMore).isFalse();
    }

    @Test
    void publishNextBatch_shouldNotPublishLaterItems_whenFirstPublishFails() {
        when(outboxRepository.findBatch(BATCH_SIZE))
                .thenReturn(List.of(item("a", "OrderPlaced"), item("b", "ReportRequested")));
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(SdkClientException.create("sns down"));

        publisher.publishNextBatch();

        var captor = ArgumentCaptor.forClass(PublishRequest.class);
        verify(snsClient).publish(captor.capture());
        assertThat(captor.getValue().messageAttributes().get("eventType").stringValue())
                .isEqualTo("OrderPlaced");
    }

    @Test
    void publishNextBatch_shouldContinueAndReturnTrue_whenDeleteFailsAfterPublish() {
        when(outboxRepository.findBatch(BATCH_SIZE))
                .thenReturn(List.of(item("a", "OrderPlaced"), item("b", "ReportRequested")));
        doThrow(SdkClientException.create("dynamo down")).when(outboxRepository).delete("a");

        var hasMore = publisher.publishNextBatch();

        verify(snsClient, times(2)).publish(any(PublishRequest.class));
        verify(outboxRepository).delete("b");
        assertThat(hasMore).isTrue();
    }

    @Test
    void publishNextBatch_shouldReturnFalse_whenEveryPublishFails() {
        when(outboxRepository.findBatch(anyInt())).thenReturn(List.of(item("a", "OrderPlaced")));
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(SdkClientException.create("sns down"));

        assertThat(publisher.publishNextBatch()).isFalse();
        verify(outboxRepository, never()).delete(any());
    }

    private static OutboxItem item(String id, String eventType) {
        return new OutboxItem(id, eventType, "{\"a\":1}", Instant.EPOCH);
    }
}
