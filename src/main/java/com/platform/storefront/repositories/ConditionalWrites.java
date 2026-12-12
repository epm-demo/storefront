package com.platform.storefront.repositories;

import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;

final class ConditionalWrites {

    private ConditionalWrites() {}

    static Expression attributeNotExists(String attribute) {
        return Expression.builder()
                .expression("attribute_not_exists(#attribute)")
                .putExpressionName("#attribute", attribute)
                .build();
    }

    static <T> boolean put(DynamoDbTable<T> table, T item, Expression condition) {
        return isApplied(() -> table.putItem(request -> request.item(item).conditionExpression(condition)));
    }

    static boolean isApplied(Runnable conditionalWrite) {
        try {
            conditionalWrite.run();
            return true;
        } catch (ConditionalCheckFailedException e) {
            return false;
        }
    }
}
