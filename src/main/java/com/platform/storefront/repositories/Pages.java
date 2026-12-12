package com.platform.storefront.repositories;

import com.platform.storefront.service.exceptions.InvalidCursorException;
import java.util.function.Supplier;
import software.amazon.awssdk.core.pagination.sync.SdkIterable;
import software.amazon.awssdk.enhanced.dynamodb.model.Page;
import software.amazon.awssdk.services.dynamodb.model.DynamoDbException;

final class Pages {

    private static final String VALIDATION_ERROR_CODE = "ValidationException";

    private Pages() {}

    static <T> Page<T> first(SdkIterable<Page<T>> pages) {
        return pages.iterator().next();
    }

    static <T> Page<T> firstWithCursor(Supplier<SdkIterable<Page<T>>> query, boolean hasCursor) {
        try {
            return first(query.get());
        } catch (DynamoDbException e) {
            if (hasCursor && isValidationFailure(e)) {
                throw new InvalidCursorException();
            }
            throw e;
        }
    }

    private static boolean isValidationFailure(DynamoDbException e) {
        return e.awsErrorDetails() != null && VALIDATION_ERROR_CODE.equals(e.awsErrorDetails().errorCode());
    }
}
