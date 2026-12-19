package com.platform.storefront.config.health;

import com.platform.storefront.config.DynamoDbProperties;
import com.platform.storefront.domain.folder.Folders;
import java.time.Duration;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;

@Component
@RequiredArgsConstructor
class DynamoDbHealthIndicator extends AbstractHealthIndicator {

    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(2);
    private static final String PARTITION_ATTRIBUTE = "pk";
    private static final String SORT_ATTRIBUTE = "folderId";

    private final DynamoDbClient dynamoDb;
    private final DynamoDbProperties properties;

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        dynamoDb.getItem(rootFolderLookup());
        builder.up();
    }

    private GetItemRequest rootFolderLookup() {
        return GetItemRequest.builder()
                .tableName(properties.tables().folders())
                .key(Map.of(
                        PARTITION_ATTRIBUTE, AttributeValue.fromS(Folders.PARTITION_KEY),
                        SORT_ATTRIBUTE, AttributeValue.fromS(Folders.ROOT_ID)))
                .projectionExpression(SORT_ATTRIBUTE)
                .overrideConfiguration(override -> override.apiCallTimeout(PROBE_TIMEOUT))
                .build();
    }
}
