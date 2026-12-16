package com.platform.storefront.repositories;

import com.platform.storefront.config.DynamoDbProperties;
import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.outbox.OutboxItem;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest;
import software.amazon.awssdk.enhanced.dynamodb.model.TransactUpdateItemEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.CancellationReason;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

@Repository
@RequiredArgsConstructor
public class ClientRepository {

    private static final Expression LOGIN_LINK_NOT_PUBLISHED = Expression.builder()
            .expression("attribute_not_exists(loginLinkPublishedVersion) OR loginLinkPublishedVersion < :version")
            .putExpressionValue(":version", AttributeValue.fromN(String.valueOf(ClientItem.LOGIN_LINK_VERSION)))
            .build();
    private static final Expression EXISTING_CLIENT_NOT_PUBLISHED = Expression.builder()
            .expression("attribute_exists(clientId) AND (attribute_not_exists(loginLinkPublishedVersion)"
                    + " OR loginLinkPublishedVersion < :version)")
            .putExpressionValue(":version", AttributeValue.fromN(String.valueOf(ClientItem.LOGIN_LINK_VERSION)))
            .build();
    private static final String CONDITION_FAILED = "ConditionalCheckFailed";

    private final DynamoDbEnhancedClient dynamoDb;
    private final DynamoDbProperties properties;

    public void save(ClientItem client) {
        table().putItem(client);
    }

    public void saveWithOutbox(ClientItem client, OutboxItem outboxItem) {
        dynamoDb.transactWriteItems(request -> request
                .addPutItem(table(), client)
                .addPutItem(outbox(), outboxItem));
    }

    public List<ClientItem> findLoginLinkNotPublished() {
        return table().scan(request -> request.filterExpression(LOGIN_LINK_NOT_PUBLISHED))
                .items()
                .stream()
                .toList();
    }

    public boolean markLoginLinkPublished(String clientId, OutboxItem outboxItem) {
        var published = new ClientItem();
        published.setClientId(clientId);
        published.setLoginLinkPublishedVersion(ClientItem.LOGIN_LINK_VERSION);
        var update = TransactUpdateItemEnhancedRequest.builder(ClientItem.class)
                .item(published)
                .ignoreNulls(true)
                .conditionExpression(EXISTING_CLIENT_NOT_PUBLISHED)
                .build();
        try {
            dynamoDb.transactWriteItems(request -> request
                    .addUpdateItem(table(), update)
                    .addPutItem(outbox(), outboxItem));
            return true;
        } catch (TransactionCanceledException e) {
            if (isLostRace(e)) {
                return false;
            }
            throw e;
        }
    }

    public Optional<ClientItem> findBySubject(String subjectId) {
        var request = QueryEnhancedRequest.builder()
                .queryConditional(QueryConditional.keyEqualTo(key -> key.partitionValue(subjectId)))
                .limit(1)
                .build();
        var page = Pages.first(table().index(ClientItem.BY_SUBJECT_INDEX).query(request));
        return page.items().stream().findFirst();
    }

    private static boolean isLostRace(TransactionCanceledException e) {
        return e.cancellationReasons().stream().map(CancellationReason::code).anyMatch(CONDITION_FAILED::equals);
    }

    private DynamoDbTable<OutboxItem> outbox() {
        return dynamoDb.table(properties.tables().outbox(), TableSchemas.OUTBOX);
    }

    private DynamoDbTable<ClientItem> table() {
        return dynamoDb.table(properties.tables().clients(), TableSchemas.CLIENTS);
    }
}
