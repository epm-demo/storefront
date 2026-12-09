package com.platform.storefront.domain.outbox;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;

@Data
@NoArgsConstructor
@AllArgsConstructor
@DynamoDbBean
public class OutboxItem {

    private String outboxId;
    private String eventType;
    private String envelope;
    private Instant createdAt;

    @DynamoDbPartitionKey
    public String getOutboxId() {
        return outboxId;
    }
}
