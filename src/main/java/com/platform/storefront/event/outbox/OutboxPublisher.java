package com.platform.storefront.event.outbox;

import com.platform.storefront.config.OutboxProperties;
import com.platform.storefront.config.messaging.SnsTopic;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.OutboxRepository;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.http.HttpStatusCode;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;

@Slf4j
@Component
@ConditionalOnBooleanProperty("storefront.outbox.enabled")
@RequiredArgsConstructor
public class OutboxPublisher {

    private static final String EVENT_TYPE_ATTRIBUTE = "eventType";
    private static final String STRING_DATA_TYPE = "String";
    private static final String KMS_ERROR_CODE_PREFIX = "KMS";
    private static final Set<String> TOPIC_WIDE_BAD_REQUEST_CODES = Set.of("ExpiredToken", "ExpiredTokenException",
            "RequestExpired");

    private final OutboxRepository outboxRepository;
    private final SnsClient snsClient;
    private final SnsTopic topic;
    private final OutboxProperties properties;
    private final Clock clock;

    public boolean publishNextBatch() {
        var batch = outboxRepository.findBatch(properties.batchSize());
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
        } catch (AwsServiceException e) {
            return settleRefusal(item, e);
        } catch (SdkException e) {
            return deferRemaining(item, e);
        }
        deleteAfterPublish(item);
        return true;
    }

    private boolean settleRefusal(OutboxItem item, AwsServiceException e) {
        if (isTopicWide(e)) {
            return deferRemaining(item, e);
        }
        log.atError()
                .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_REJECTED)
                .addKeyValue("outboxId", item.getOutboxId())
                .addKeyValue("eventType", item.getEventType())
                .addKeyValue("statusCode", e.statusCode())
                .setCause(e)
                .log("SNS permanently rejected outbox item, marking it failed");
        item.markFailed(clock.instant(), e.getMessage());
        return storeFailure(item);
    }

    private boolean storeFailure(OutboxItem item) {
        try {
            outboxRepository.markFailed(item);
            return true;
        } catch (SdkException e) {
            return deferRemaining(item, e);
        }
    }

    private boolean deferRemaining(OutboxItem item, SdkException e) {
        log.atWarn()
                .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_DEFERRED)
                .addKeyValue("outboxId", item.getOutboxId())
                .addKeyValue("eventType", item.getEventType())
                .setCause(e)
                .log("Outbox batch stopped, remaining items left for the next run");
        return false;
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

    private static boolean isTopicWide(AwsServiceException e) {
        return e.statusCode() != HttpStatusCode.BAD_REQUEST
                || e.isThrottlingException()
                || e.isClockSkewException()
                || TOPIC_WIDE_BAD_REQUEST_CODES.contains(errorCode(e))
                || errorCode(e).startsWith(KMS_ERROR_CODE_PREFIX);
    }

    private static String errorCode(AwsServiceException e) {
        return Optional.ofNullable(e.awsErrorDetails())
                .map(AwsErrorDetails::errorCode)
                .orElse("");
    }

    private PublishRequest toPublishRequest(OutboxItem item) {
        var eventTypeAttribute = MessageAttributeValue.builder()
                .dataType(STRING_DATA_TYPE)
                .stringValue(item.getEventType())
                .build();
        return PublishRequest.builder()
                .topicArn(topic.arn())
                .message(item.getEnvelope())
                .messageAttributes(Map.of(EVENT_TYPE_ATTRIBUTE, eventTypeAttribute))
                .build();
    }
}
