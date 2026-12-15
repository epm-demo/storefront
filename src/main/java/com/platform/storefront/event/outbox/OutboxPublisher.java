package com.platform.storefront.event.outbox;

import com.platform.storefront.config.OutboxProperties;
import com.platform.storefront.config.messaging.SnsTopic;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.OutboxRepository;
import java.time.Clock;
import java.util.HashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;

@Slf4j
@Component
@ConditionalOnBooleanProperty("storefront.outbox.enabled")
@RequiredArgsConstructor
public class OutboxPublisher {

    private static final String EVENT_TYPE_ATTRIBUTE = "eventType";
    private static final String TRACEPARENT_ATTRIBUTE = "traceparent";
    private static final String STRING_DATA_TYPE = "String";

    private final OutboxRepository outboxRepository;
    private final SnsClient snsClient;
    private final SnsTopic topic;
    private final OutboxProperties properties;
    private final Clock clock;

    public boolean publishNextBatch() {
        var batch = outboxRepository.findDueBatch(clock.instant(), properties.batchSize());
        var published = 0;
        for (var item : batch) {
            if (!tryPublish(item)) {
                logBatchPublished(published);
                return false;
            }
            published++;
        }
        logBatchPublished(published);
        return batch.size() == properties.batchSize();
    }

    private void logBatchPublished(int published) {
        if (published > 0) {
            log.atInfo()
                    .addKeyValue("event", LogEvent.OUTBOX_BATCH_PUBLISHED)
                    .addKeyValue("published", published)
                    .log("Outbox batch published");
        }
    }

    private boolean tryPublish(OutboxItem item) {
        try {
            snsClient.publish(toPublishRequest(item));
        } catch (SdkException e) {
            return settleFailure(item, e);
        }
        deleteAfterPublish(item);
        return true;
    }

    private boolean settleFailure(OutboxItem item, SdkException e) {
        if (SnsMessageFaults.isCausedByMessage(e)) {
            return markFailed(item, e);
        }
        deferRetry(item, e);
        return false;
    }

    private boolean markFailed(OutboxItem item, SdkException e) {
        log.atError()
                .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_REJECTED)
                .addKeyValue("outboxId", item.getOutboxId())
                .addKeyValue("eventType", item.getEventType())
                .addKeyValue("errorCode", SnsMessageFaults.errorCode(e))
                .setCause(e)
                .log("SNS refused the outbox item itself, marking it failed");
        item.markFailed(clock.instant(), e.getMessage());
        try {
            outboxRepository.markFailed(item);
            return true;
        } catch (SdkException storeFailure) {
            logDeferred(item, storeFailure);
            return false;
        }
    }

    private void deferRetry(OutboxItem item, SdkException e) {
        var delay = properties.retry().delayAfter(item.getAttempts() + 1);
        item.deferRetry(clock.instant().plus(delay));
        logDeferred(item, e);
        try {
            outboxRepository.deferRetry(item);
        } catch (SdkException storeFailure) {
            logDeferred(item, storeFailure);
        }
    }

    private void logDeferred(OutboxItem item, SdkException e) {
        log.atWarn()
                .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_DEFERRED)
                .addKeyValue("outboxId", item.getOutboxId())
                .addKeyValue("eventType", item.getEventType())
                .addKeyValue("attempts", item.getAttempts())
                .addKeyValue("nextAttemptAt", item.getNextAttemptAt())
                .addKeyValue("errorCode", SnsMessageFaults.errorCode(e))
                .setCause(e)
                .log("Outbox item not settled, it will be retried later");
    }

    private void deleteAfterPublish(OutboxItem item) {
        try {
            outboxRepository.delete(item.getOutboxId());
        } catch (SdkException e) {
            log.atWarn()
                    .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_DEFERRED)
                    .addKeyValue("outboxId", item.getOutboxId())
                    .setCause(e)
                    .log("Published outbox item not deleted, it will be republished");
        }
    }

    private PublishRequest toPublishRequest(OutboxItem item) {
        var attributes = new HashMap<String, MessageAttributeValue>();
        attributes.put(EVENT_TYPE_ATTRIBUTE, stringAttribute(item.getEventType()));
        if (item.getTraceparent() != null) {
            attributes.put(TRACEPARENT_ATTRIBUTE, stringAttribute(item.getTraceparent()));
        }
        return PublishRequest.builder()
                .topicArn(topic.arn())
                .message(item.getEnvelope())
                .messageAttributes(attributes)
                .build();
    }

    private MessageAttributeValue stringAttribute(String value) {
        return MessageAttributeValue.builder()
                .dataType(STRING_DATA_TYPE)
                .stringValue(value)
                .build();
    }
}
