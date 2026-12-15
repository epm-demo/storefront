package com.platform.storefront.domain.outbox;

import java.time.Instant;
import lombok.Data;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;

@Data
@NoArgsConstructor
@DynamoDbBean
public class OutboxItem {

    private static final int FAILURE_REASON_MAX_LENGTH = 500;

    private String outboxId;
    private String eventType;
    private String envelope;
    private Instant createdAt;
    private Instant failedAt;
    private String failureReason;
    private int attempts;
    private Instant nextAttemptAt;
    private String traceparent;

    public OutboxItem(String outboxId, String eventType, String envelope, Instant createdAt) {
        this.outboxId = outboxId;
        this.eventType = eventType;
        this.envelope = envelope;
        this.createdAt = createdAt;
    }

    @DynamoDbPartitionKey
    public String getOutboxId() {
        return outboxId;
    }

    public void deferRetry(Instant nextAttemptAt) {
        attempts++;
        this.nextAttemptAt = nextAttemptAt;
    }

    public boolean isDueAt(Instant now) {
        return nextAttemptAt == null || !nextAttemptAt.isAfter(now);
    }

    public void markFailed(Instant failedAt, String reason) {
        attempts++;
        this.failedAt = failedAt;
        failureReason = reason.length() > FAILURE_REASON_MAX_LENGTH
                ? reason.substring(0, FAILURE_REASON_MAX_LENGTH)
                : reason;
    }
}
