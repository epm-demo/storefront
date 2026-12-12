package com.platform.storefront.repositories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.storefront.service.exceptions.InvalidCursorException;
import java.util.List;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.pagination.sync.SdkIterable;
import software.amazon.awssdk.enhanced.dynamodb.model.Page;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.services.dynamodb.model.DynamoDbException;

class PagesTest {

    private static final boolean WITH_CURSOR = true;
    private static final boolean WITHOUT_CURSOR = false;

    @Test
    void firstWithCursor_shouldReturnFirstPage_whenQuerySucceeds() {
        var page = Page.create(List.of("a", "b"));

        var result = Pages.firstWithCursor(() -> pagesOf(page), WITH_CURSOR);

        assertThat(result).isSameAs(page);
    }

    @Test
    void firstWithCursor_shouldThrowInvalidCursor_whenValidationFailsAndCursorSupplied() {
        assertThatThrownBy(() -> Pages.firstWithCursor(() -> failWith("ValidationException"), WITH_CURSOR))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void firstWithCursor_shouldRethrowOriginal_whenValidationFailsWithoutCursor() {
        var failure = dynamoFailure("ValidationException");

        assertThatThrownBy(() -> Pages.firstWithCursor(() -> {
            throw failure;
        }, WITHOUT_CURSOR)).isSameAs(failure);
    }

    @Test
    void firstWithCursor_shouldRethrowOriginal_whenOtherDynamoErrorAndCursorSupplied() {
        var failure = dynamoFailure("ProvisionedThroughputExceededException");

        assertThatThrownBy(() -> Pages.firstWithCursor(() -> {
            throw failure;
        }, WITH_CURSOR)).isSameAs(failure);
    }

    @Test
    void firstWithCursor_shouldRethrowOriginal_whenErrorDetailsMissingAndCursorSupplied() {
        var failure = DynamoDbException.builder().message("no details").build();

        assertThatThrownBy(() -> Pages.firstWithCursor(() -> {
            throw failure;
        }, WITH_CURSOR)).isSameAs(failure);
    }

    private static SdkIterable<Page<String>> pagesOf(Page<String> page) {
        return () -> List.of(page).iterator();
    }

    private static SdkIterable<Page<String>> failWith(String errorCode) {
        throw dynamoFailure(errorCode);
    }

    private static DynamoDbException dynamoFailure(String errorCode) {
        var details = AwsErrorDetails.builder().errorCode(errorCode).build();
        return (DynamoDbException) DynamoDbException.builder().awsErrorDetails(details).build();
    }
}
