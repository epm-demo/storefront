package com.platform.storefront.repositories;

import com.platform.storefront.config.DynamoDbProperties;
import com.platform.storefront.domain.product.ProductItem;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

@Repository
@RequiredArgsConstructor
public class ProductRepository {

    private static final String BROWSE_FOLDER_ATTRIBUTE = "browseFolderId";
    private static final Set<String> BY_FOLDER_KEY = Set.of("productId", BROWSE_FOLDER_ATTRIBUTE, "browseName");

    private final DynamoDbEnhancedClient dynamoDb;
    private final DynamoDbProperties properties;

    public Optional<ProductItem> find(String productId) {
        return Optional.ofNullable(table().getItem(Key.builder().partitionValue(productId).build()));
    }

    public boolean createIfAbsent(ProductItem product) {
        return ConditionalWrites.put(table(), product, ConditionalWrites.attributeNotExists("productId"));
    }

    public boolean replaceIfVersion(ProductItem updated, long expectedVersion) {
        return ConditionalWrites.put(table(), updated, versionEquals(expectedVersion));
    }

    public FolderPage findByFolder(String folderId, int limit, Optional<String> cursor) {
        var request = QueryEnhancedRequest.builder()
                .queryConditional(QueryConditional.keyEqualTo(key -> key.partitionValue(folderId)))
                .scanIndexForward(true)
                .limit(limit);
        cursor.map(value -> Cursors.decode(value, BY_FOLDER_KEY, BROWSE_FOLDER_ATTRIBUTE, folderId))
                .ifPresent(request::exclusiveStartKey);
        var page = Pages.firstWithCursor(() -> table().index(ProductItem.BY_FOLDER_INDEX).query(request.build()),
                cursor.isPresent());
        return new FolderPage(page.items(), Cursors.encode(page.lastEvaluatedKey()));
    }

    private static Expression versionEquals(long expectedVersion) {
        return Expression.builder()
                .expression("#version = :expected")
                .putExpressionName("#version", "version")
                .putExpressionValue(":expected", AttributeValue.fromN(Long.toString(expectedVersion)))
                .build();
    }

    private DynamoDbTable<ProductItem> table() {
        return dynamoDb.table(properties.tables().products(), TableSchemas.PRODUCTS);
    }
}
