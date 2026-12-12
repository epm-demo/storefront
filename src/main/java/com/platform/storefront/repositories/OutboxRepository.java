package com.platform.storefront.repositories;

import com.platform.storefront.config.DynamoDbProperties;
import com.platform.storefront.domain.outbox.OutboxItem;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.Key;

@Repository
@RequiredArgsConstructor
public class OutboxRepository {

    private static final Expression UNFAILED = Expression.builder()
            .expression("attribute_not_exists(failedAt)")
            .build();

    private final DynamoDbEnhancedClient dynamoDb;
    private final DynamoDbProperties properties;

    public void save(OutboxItem item) {
        table().putItem(item);
    }

    public List<OutboxItem> findBatch(int limit) {
        return table().scan(request -> request.filterExpression(UNFAILED))
                .items()
                .stream()
                .limit(limit)
                .toList();
    }

    public void markFailed(OutboxItem item) {
        table().updateItem(item);
    }

    public void delete(String outboxId) {
        table().deleteItem(Key.builder().partitionValue(outboxId).build());
    }

    private DynamoDbTable<OutboxItem> table() {
        return dynamoDb.table(properties.tables().outbox(), TableSchemas.OUTBOX);
    }
}
