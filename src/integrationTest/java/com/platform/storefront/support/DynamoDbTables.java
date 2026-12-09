package com.platform.storefront.support;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.GlobalSecondaryIndex;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ProjectionType;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;

public final class DynamoDbTables {

    public static final String FOLDERS = "storefront-folders";
    public static final String PRODUCTS = "storefront-products";
    public static final String CLIENTS = "storefront-clients";
    public static final String ORDERS = "storefront-orders";
    public static final String OUTBOX = "storefront-outbox";

    private static final Map<String, List<String>> KEY_ATTRIBUTES = Map.of(
            FOLDERS, List.of("pk", "folderId"),
            PRODUCTS, List.of("productId"),
            CLIENTS, List.of("clientId"),
            ORDERS, List.of("clientId", "orderId"),
            OUTBOX, List.of("outboxId"));

    private static final DynamoDbTables INSTANCE = new DynamoDbTables();

    private final DynamoDbClient client;

    private DynamoDbTables() {
        client = TestContainers.awsClient(DynamoDbClient.builder());
        createTables();
    }

    public static DynamoDbTables instance() {
        return INSTANCE;
    }

    public DynamoDbClient client() {
        return client;
    }

    public List<Map<String, AttributeValue>> items(String table) {
        return client.scanPaginator(request -> request.tableName(table))
                .items()
                .stream()
                .toList();
    }

    public void truncate() {
        KEY_ATTRIBUTES.forEach(this::deleteAllItems);
    }

    private void deleteAllItems(String table, List<String> keyAttributes) {
        items(table).forEach(item -> client.deleteItem(request -> request
                .tableName(table)
                .key(keyOf(item, keyAttributes))));
    }

    private static Map<String, AttributeValue> keyOf(Map<String, AttributeValue> item, List<String> keyAttributes) {
        return keyAttributes.stream().collect(Collectors.toMap(attribute -> attribute, item::get));
    }

    private void createTables() {
        client.createTable(table(FOLDERS, List.of(hashKey("pk"), rangeKey("folderId")))
                .attributeDefinitions(stringAttribute("pk"), stringAttribute("folderId"))
                .build());
        client.createTable(table(PRODUCTS, List.of(hashKey("productId")))
                .attributeDefinitions(stringAttribute("productId"), stringAttribute("browseFolderId"),
                        stringAttribute("browseName"))
                .globalSecondaryIndexes(index("by-folder", hashKey("browseFolderId"), rangeKey("browseName")))
                .build());
        client.createTable(table(CLIENTS, List.of(hashKey("clientId")))
                .attributeDefinitions(stringAttribute("clientId"), stringAttribute("subjectId"))
                .globalSecondaryIndexes(index("by-subject", hashKey("subjectId")))
                .build());
        client.createTable(table(ORDERS, List.of(hashKey("clientId"), rangeKey("orderId")))
                .attributeDefinitions(stringAttribute("clientId"), stringAttribute("orderId"))
                .build());
        client.createTable(table(OUTBOX, List.of(hashKey("outboxId")))
                .attributeDefinitions(stringAttribute("outboxId"))
                .build());
    }

    private static CreateTableRequest.Builder table(String name, List<KeySchemaElement> keySchema) {
        return CreateTableRequest.builder()
                .tableName(name)
                .billingMode(BillingMode.PAY_PER_REQUEST)
                .keySchema(keySchema);
    }

    private static GlobalSecondaryIndex index(String name, KeySchemaElement... keySchema) {
        return GlobalSecondaryIndex.builder()
                .indexName(name)
                .keySchema(keySchema)
                .projection(projection -> projection.projectionType(ProjectionType.ALL))
                .build();
    }

    private static AttributeDefinition stringAttribute(String name) {
        return AttributeDefinition.builder()
                .attributeName(name)
                .attributeType(ScalarAttributeType.S)
                .build();
    }

    private static KeySchemaElement hashKey(String name) {
        return KeySchemaElement.builder().attributeName(name).keyType(KeyType.HASH).build();
    }

    private static KeySchemaElement rangeKey(String name) {
        return KeySchemaElement.builder().attributeName(name).keyType(KeyType.RANGE).build();
    }
}
