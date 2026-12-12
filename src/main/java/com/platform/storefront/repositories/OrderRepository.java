package com.platform.storefront.repositories;

import com.platform.storefront.config.DynamoDbProperties;
import com.platform.storefront.domain.order.OrderItem;
import com.platform.storefront.domain.order.OrderStatus;
import com.platform.storefront.domain.outbox.OutboxItem;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.model.IgnoreNullsMode;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest;
import software.amazon.awssdk.enhanced.dynamodb.model.TransactPutItemEnhancedRequest;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

@Repository
@RequiredArgsConstructor
public class OrderRepository {

    private static final String CLIENT_ATTRIBUTE = "clientId";
    private static final Set<String> ORDER_KEY = Set.of(CLIENT_ATTRIBUTE, "orderId");
    private static final Expression PENDING_ORDER_EXISTS = Expression.builder()
            .expression("attribute_exists(orderId) AND #status = :pending")
            .putExpressionName("#status", "status")
            .putExpressionValue(":pending", AttributeValue.fromS(OrderStatus.PENDING.name()))
            .build();

    private final DynamoDbEnhancedClient dynamoDb;
    private final DynamoDbProperties properties;

    public void saveWithOutbox(OrderItem order, OutboxItem outboxItem) {
        var newOrder = TransactPutItemEnhancedRequest.builder(OrderItem.class)
                .item(order)
                .conditionExpression(ConditionalWrites.attributeNotExists("orderId"))
                .build();
        dynamoDb.transactWriteItems(request -> request
                .addPutItem(orders(), newOrder)
                .addPutItem(outbox(), outboxItem));
    }

    public Optional<OrderItem> find(String clientId, String orderId) {
        var key = Key.builder().partitionValue(clientId).sortValue(orderId).build();
        return Optional.ofNullable(orders().getItem(key));
    }

    public OrderPage findByClient(String clientId, int limit, Optional<String> cursor) {
        var request = QueryEnhancedRequest.builder()
                .queryConditional(QueryConditional.keyEqualTo(key -> key.partitionValue(clientId)))
                .scanIndexForward(false)
                .limit(limit);
        cursor.map(value -> Cursors.decode(value, ORDER_KEY, CLIENT_ATTRIBUTE, clientId))
                .ifPresent(request::exclusiveStartKey);
        var page = Pages.firstWithCursor(() -> orders().query(request.build()), cursor.isPresent());
        return new OrderPage(page.items(), Cursors.encode(page.lastEvaluatedKey()));
    }

    public boolean decide(String clientId, String orderId, OrderStatus status, Optional<String> reason) {
        if (status == OrderStatus.PENDING) {
            throw new IllegalArgumentException("A decision cannot set the status to PENDING");
        }
        var decision = OrderItem.builder().clientId(clientId).orderId(orderId).status(status.name()).build();
        reason.ifPresent(decision::setRejectReason);
        return ConditionalWrites.isApplied(() -> orders().updateItem(request -> request
                .item(decision)
                .ignoreNullsMode(IgnoreNullsMode.SCALAR_ONLY)
                .conditionExpression(PENDING_ORDER_EXISTS)));
    }

    private DynamoDbTable<OrderItem> orders() {
        return dynamoDb.table(properties.tables().orders(), TableSchemas.ORDERS);
    }

    private DynamoDbTable<OutboxItem> outbox() {
        return dynamoDb.table(properties.tables().outbox(), TableSchemas.OUTBOX);
    }
}
