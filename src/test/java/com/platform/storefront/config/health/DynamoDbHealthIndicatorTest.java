package com.platform.storefront.config.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.config.DynamoDbProperties;
import com.platform.storefront.domain.folder.Folders;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.health.contributor.Status;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;

class DynamoDbHealthIndicatorTest {

    private static final String FOLDERS_TABLE = "storefront-folders";

    private final DynamoDbClient dynamoDb = mock(DynamoDbClient.class);
    private final DynamoDbProperties properties = new DynamoDbProperties(
            new DynamoDbProperties.Tables(FOLDERS_TABLE, "products", "clients", "orders", "outbox"));
    private final DynamoDbHealthIndicator indicator = new DynamoDbHealthIndicator(dynamoDb, properties);

    @Test
    void health_shouldBeUp_whenRootFolderLookupAnswers() {
        when(dynamoDb.getItem(any(GetItemRequest.class))).thenReturn(GetItemResponse.builder().build());

        var health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void health_shouldBeDown_whenLookupTimesOut() {
        when(dynamoDb.getItem(any(GetItemRequest.class)))
                .thenThrow(ApiCallTimeoutException.create(Duration.ofSeconds(2).toMillis()));

        var health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
    }

    @Test
    void health_shouldLookUpRootFolderWithShortTimeout_whenChecked() {
        var request = ArgumentCaptor.forClass(GetItemRequest.class);
        when(dynamoDb.getItem(request.capture())).thenReturn(GetItemResponse.builder().build());

        indicator.health();

        var sent = request.getValue();
        assertThat(sent.tableName()).isEqualTo(FOLDERS_TABLE);
        assertThat(sent.key().get("pk").s()).isEqualTo(Folders.PARTITION_KEY);
        assertThat(sent.key().get("folderId").s()).isEqualTo(Folders.ROOT_ID);
        assertThat(sent.overrideConfiguration()).get()
                .extracting(override -> override.apiCallTimeout().orElseThrow())
                .isEqualTo(Duration.ofSeconds(2));
        verify(dynamoDb).getItem(sent);
    }
}
