package com.platform.storefront.event.outbox;

import com.platform.storefront.config.OutboxProperties;
import com.platform.storefront.config.messaging.SnsTopic;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.OutboxRepository;
import java.util.Map;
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
    private static final String STRING_DATA_TYPE = "String";

    private final OutboxRepository outboxRepository;
    private final SnsClient snsClient;
    private final SnsTopic topic;
    private final OutboxProperties properties;

    public boolean publishNextBatch() {
        var batch = outboxRepository.findBatch(properties.batchSize());
        var published = 0;
        for (var item : batch) {
            if (!tryPublish(item)) {
                break;
            }
            deleteAfterPublish(item);
            published++;
        }
        if (published > 0) {
            log.atInfo()
                    .addKeyValue("event", LogEvent.OUTBOX_BATCH_PUBLISHED)
                    .addKeyValue("published", published)
                    .log("Outbox batch published");
        }
        return published == properties.batchSize();
    }

    private boolean tryPublish(OutboxItem item) {
        try {
            snsClient.publish(toPublishRequest(item));
            return true;
        } catch (SdkException e) {
            log.atWarn()
                    .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_DEFERRED)
                    .addKeyValue("outboxId", item.getOutboxId())
                    .addKeyValue("eventType", item.getEventType())
                    .setCause(e)
                    .log("Outbox batch stopped, remaining items left for the next run");
            return false;
        }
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
