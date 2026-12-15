package com.platform.storefront.event.outbox;

import static com.platform.storefront.fixture.ItemFixtures.outbox;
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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.SnsException;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    private static final String TOPIC_ARN = "arn:aws:sns:local:000000000000:events";
    private static final int BATCH_SIZE = 2;
    private static final Duration INITIAL_DELAY = Duration.ofSeconds(5);
    private static final Duration MAX_DELAY = Duration.ofMinutes(5);
    private static final Instant NOW = Instant.parse("2026-03-10T09:30:00Z");
    private static final String TRACEPARENT = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
    private static final String TRACEPARENT_ATTRIBUTE = "traceparent";
    private static final String EVENT_ID = "6f1c2d3e-8a4b-4c5d-9e0f-1a2b3c4d5e6f";
    private static final String ENVELOPE_WITH_EVENT_ID = "{\"eventId\":\"" + EVENT_ID
            + "\",\"eventType\":\"OrderPlaced\"}";

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Mock
    private OutboxRepository outboxRepository;

    @Mock
    private SnsClient snsClient;

    private OutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        var properties = new OutboxProperties(true, Duration.ofSeconds(1), BATCH_SIZE,
                new OutboxProperties.Retry(INITIAL_DELAY, MAX_DELAY));
        publisher = new OutboxPublisher(outboxRepository, snsClient, new SnsTopic(TOPIC_ARN), properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void publishNextBatch_shouldPublishToTopicWithEventTypeAttribute_whenItemPending() {
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(item("a", "OrderPlaced")));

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
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(item("a", "OrderPlaced")));

        publisher.publishNextBatch();

        verify(outboxRepository).delete("a");
    }

    @Test
    void publishNextBatch_shouldReturnTrue_whenFullBatchPublished() {
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE))
                .thenReturn(List.of(item("a", "OrderPlaced"), item("b", "ReportRequested")));

        assertThat(publisher.publishNextBatch()).isTrue();
    }

    @Test
    void publishNextBatch_shouldReturnFalse_whenBatchIsNotFull() {
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(item("a", "OrderPlaced")));

        assertThat(publisher.publishNextBatch()).isFalse();
    }

    @Test
    void publishNextBatch_shouldReturnFalseAndPublishNothing_whenOutboxEmpty() {
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of());

        assertThat(publisher.publishNextBatch()).isFalse();
        verify(snsClient, never()).publish(any(PublishRequest.class));
        verify(outboxRepository, never()).delete(any());
    }

    @Test
    void publishNextBatch_shouldStopAtFirstFailure_whenPublishFails() {
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE))
                .thenReturn(List.of(item("a", "OrderPlaced"), item("b", "ReportRequested")));
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(SdkClientException.create("sns down"));

        var hasMore = publisher.publishNextBatch();

        verify(snsClient, times(1)).publish(any(PublishRequest.class));
        verify(outboxRepository, never()).delete(any());
        assertThat(hasMore).isFalse();
    }

    @Test
    void publishNextBatch_shouldLeaveLaterItemsUntouched_whenEarlierPublishFails() {
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE))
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
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE))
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
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE))
                .thenReturn(List.of(item("a", "OrderPlaced"), item("b", "ReportRequested")));
        doThrow(SdkClientException.create("dynamo down")).when(outboxRepository).delete("a");

        var hasMore = publisher.publishNextBatch();

        verify(snsClient, times(2)).publish(any(PublishRequest.class));
        verify(outboxRepository).delete("b");
        assertThat(hasMore).isTrue();
    }

    @Test
    void publishNextBatch_shouldReturnFalse_whenEveryPublishFails() {
        when(outboxRepository.findDueBatch(any(Instant.class), anyInt())).thenReturn(List.of(item("a", "OrderPlaced")));
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(SdkClientException.create("sns down"));

        assertThat(publisher.publishNextBatch()).isFalse();
        verify(outboxRepository, never()).delete(any());
    }

    @Test
    void publishNextBatch_shouldMarkItemFailedAndPublishNext_whenSnsRejectsItPermanently() {
        var rejected = item("a", "OrderPlaced");
        var next = item("b", "ReportRequested");
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(rejected, next));
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(snsRefusal(400, "InvalidParameter", "Message too long"))
                .thenReturn(null);

        var hasMore = publisher.publishNextBatch();

        verify(outboxRepository).markFailed(rejected);
        verify(outboxRepository, never()).delete("a");
        verify(outboxRepository).delete("b");
        assertThat(rejected.getFailedAt()).isEqualTo(NOW);
        assertThat(rejected.getFailureReason()).contains("Message too long");
        assertThat(hasMore).isTrue();
    }

    @ParameterizedTest
    @MethodSource("transientFailures")
    void publishNextBatch_shouldStopBatchAndKeepItemsPending_whenSnsFailureIsTransient(RuntimeException failure) {
        var first = item("a", "OrderPlaced");
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(first, item("b", "ReportRequested")));
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(failure);

        var hasMore = publisher.publishNextBatch();

        verify(snsClient, times(1)).publish(any(PublishRequest.class));
        verify(outboxRepository, never()).markFailed(any());
        verify(outboxRepository, never()).delete(any());
        verify(outboxRepository).deferRetry(first);
        assertThat(first.getFailedAt()).isNull();
        assertThat(first.getAttempts()).isEqualTo(1);
        assertThat(first.getNextAttemptAt()).isEqualTo(NOW.plus(INITIAL_DELAY));
        assertThat(hasMore).isFalse();
    }

    @Test
    void publishNextBatch_shouldDoubleDelayUpToCap_whenPublishKeepsFailing() {
        var stuck = item("a", "OrderPlaced");
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(stuck));
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(SdkClientException.create("sns down"));

        var delays = IntStream.range(0, 8).mapToObj(attempt -> {
            publisher.publishNextBatch();
            return Duration.between(NOW, stuck.getNextAttemptAt());
        }).toList();

        assertThat(delays).containsExactly(Duration.ofSeconds(5), Duration.ofSeconds(10), Duration.ofSeconds(20),
                Duration.ofSeconds(40), Duration.ofSeconds(80), Duration.ofSeconds(160), MAX_DELAY, MAX_DELAY);
        assertThat(stuck.getFailedAt()).isNull();
    }

    @Test
    void publishNextBatch_shouldStopBatch_whenStoringRetryStateFails() {
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE))
                .thenReturn(List.of(item("a", "OrderPlaced"), item("b", "ReportRequested")));
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(SdkClientException.create("sns down"));
        doThrow(SdkClientException.create("dynamo down")).when(outboxRepository).deferRetry(any());

        var hasMore = publisher.publishNextBatch();

        verify(snsClient, times(1)).publish(any(PublishRequest.class));
        assertThat(hasMore).isFalse();
    }

    @Test
    void publishNextBatch_shouldStopBatch_whenMarkingItemFailedFails() {
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE))
                .thenReturn(List.of(item("a", "OrderPlaced"), item("b", "ReportRequested")));
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(snsRefusal(400, "InvalidParameter", "Message too long"));
        doThrow(SdkClientException.create("dynamo down")).when(outboxRepository).markFailed(any());

        var hasMore = publisher.publishNextBatch();

        verify(snsClient, times(1)).publish(any(PublishRequest.class));
        verify(outboxRepository, never()).delete(any());
        assertThat(hasMore).isFalse();
    }

    @Test
    void publishNextBatch_shouldTruncateFailureReason_whenSnsMessageIsLong() {
        var rejected = item("a", "OrderPlaced");
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(rejected));
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(snsRefusal(400, "InvalidParameter",
                        "Invalid parameter: Message too long " + "x".repeat(2_000)));

        publisher.publishNextBatch();

        assertThat(rejected.getFailureReason()).hasSize(500);
    }

    @Test
    void publishNextBatch_shouldSendTraceparentAttribute_whenStored() {
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(tracedItem("a")));

        publisher.publishNextBatch();

        var attribute = singlePublishedRequest().messageAttributes().get(TRACEPARENT_ATTRIBUTE);
        assertThat(attribute).isNotNull();
        assertThat(List.of(attribute.dataType(), attribute.stringValue())).containsExactly("String", TRACEPARENT);
    }

    @Test
    void publishNextBatch_shouldOmitTraceparentAttribute_whenNotStored() {
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(item("a", "OrderPlaced")));

        publisher.publishNextBatch();

        assertThat(singlePublishedRequest().messageAttributes()).containsOnlyKeys("eventType");
    }

    @Test
    void publishNextBatch_shouldKeepTraceparent_whenRetryDeferred() {
        var traced = tracedItem("a");
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(traced));
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(SdkClientException.create("sns down"))
                .thenThrow(SdkClientException.create("sns down"))
                .thenReturn(null);

        IntStream.range(0, 3).forEach(attempt -> publisher.publishNextBatch());

        var captor = ArgumentCaptor.forClass(PublishRequest.class);
        verify(snsClient, times(3)).publish(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(request -> request.messageAttributes().get(TRACEPARENT_ATTRIBUTE).stringValue())
                .containsExactly(TRACEPARENT, TRACEPARENT, TRACEPARENT);
    }

    @Test
    void publishNextBatch_shouldResendSameEventId_whenFirstPublishFails() {
        var pending = itemWithEventId("a");
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(pending));
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(SdkClientException.create("sns down"))
                .thenReturn(null);

        IntStream.range(0, 2).forEach(attempt -> publisher.publishNextBatch());

        assertThat(publishedRequests(2)).extracting(PublishRequest::message).containsOnly(ENVELOPE_WITH_EVENT_ID);
        assertThat(publishedRequests(2)).extracting(this::eventIdOf).containsExactly(EVENT_ID, EVENT_ID);
    }

    @Test
    void publishNextBatch_shouldResendSameEventId_whenDeleteFailsAfterPublish() {
        var pending = itemWithEventId("a");
        when(outboxRepository.findDueBatch(NOW, BATCH_SIZE)).thenReturn(List.of(pending));
        doThrow(SdkClientException.create("dynamo down")).doNothing().when(outboxRepository).delete("a");

        IntStream.range(0, 2).forEach(attempt -> publisher.publishNextBatch());

        assertThat(publishedRequests(2)).extracting(PublishRequest::message).containsOnly(ENVELOPE_WITH_EVENT_ID);
        assertThat(publishedRequests(2)).extracting(this::eventIdOf).containsExactly(EVENT_ID, EVENT_ID);
    }

    private List<PublishRequest> publishedRequests(int expectedCount) {
        var captor = ArgumentCaptor.forClass(PublishRequest.class);
        verify(snsClient, times(expectedCount)).publish(captor.capture());
        return captor.getAllValues();
    }

    private String eventIdOf(PublishRequest request) {
        return jsonMapper.readTree(request.message()).get("eventId").asString();
    }

    private static OutboxItem itemWithEventId(String id) {
        return new OutboxItem(id, "OrderPlaced", ENVELOPE_WITH_EVENT_ID, Instant.EPOCH);
    }

    private PublishRequest singlePublishedRequest() {
        var captor = ArgumentCaptor.forClass(PublishRequest.class);
        verify(snsClient).publish(captor.capture());
        return captor.getValue();
    }

    private static OutboxItem tracedItem(String id) {
        var item = item(id, "OrderPlaced");
        item.setTraceparent(TRACEPARENT);
        return item;
    }

    private static Stream<Named<RuntimeException>> transientFailures() {
        return Stream.of(
                Named.of("SNS unreachable", SdkClientException.create("Unable to execute HTTP request")),
                Named.of("500 InternalError", snsRefusal(500, "InternalError", "Refused")),
                Named.of("503 ServiceUnavailable", snsRefusal(503, "ServiceUnavailable", "Refused")),
                Named.of("403 AuthorizationError", snsRefusal(403, "AuthorizationError", "Refused")),
                Named.of("429 Throttling", snsRefusal(429, "Throttling", "Refused")),
                Named.of("400 Throttling", snsRefusal(400, "Throttling", "Refused")),
                Named.of("400 ExpiredToken", snsRefusal(400, "ExpiredToken", "Refused")),
                Named.of("400 KMSDisabled", snsRefusal(400, "KMSDisabled", "Refused")),
                Named.of("400 unknown code", snsRefusal(400, "SomethingNew", "Refused")),
                Named.of("400 IncompleteSignature", snsRefusal(400, "IncompleteSignature", "Refused")),
                Named.of("400 ValidationError", snsRefusal(400, "ValidationError", "Refused")),
                Named.of("400 InvalidParameter about TopicArn",
                        snsRefusal(400, "InvalidParameter", "Invalid parameter: TopicArn")),
                Named.of("400 InvalidParameter about malformed ARN",
                        snsRefusal(400, "InvalidParameter", "Invalid parameter: arn:aws:sns:bad is not valid")),
                Named.of("404 NotFound", snsRefusal(404, "NotFound", "Topic does not exist")));
    }

    private static AwsServiceException snsRefusal(int status, String errorCode, String errorMessage) {
        return SnsException.builder()
                .statusCode(status)
                .message(errorMessage)
                .awsErrorDetails(AwsErrorDetails.builder()
                        .errorCode(errorCode)
                        .errorMessage(errorMessage)
                        .serviceName("Sns")
                        .build())
                .build();
    }

    private static OutboxItem item(String id, String eventType) {
        return outbox(id, eventType);
    }
}
