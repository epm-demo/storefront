package com.platform.storefront.repositories;

import com.platform.storefront.config.DynamoDbProperties;
import com.platform.storefront.domain.client.ClientItem;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest;

@Repository
@RequiredArgsConstructor
public class ClientRepository {

    private final DynamoDbEnhancedClient dynamoDb;
    private final DynamoDbProperties properties;

    public void save(ClientItem client) {
        table().putItem(client);
    }

    public Optional<ClientItem> findBySubject(String subjectId) {
        var request = QueryEnhancedRequest.builder()
                .queryConditional(QueryConditional.keyEqualTo(key -> key.partitionValue(subjectId)))
                .limit(1)
                .build();
        var page = Pages.first(table().index(ClientItem.BY_SUBJECT_INDEX).query(request));
        return page.items().stream().findFirst();
    }

    private DynamoDbTable<ClientItem> table() {
        return dynamoDb.table(properties.tables().clients(), TableSchemas.CLIENTS);
    }
}
