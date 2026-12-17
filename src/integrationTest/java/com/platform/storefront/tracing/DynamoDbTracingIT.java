package com.platform.storefront.tracing;

import static com.platform.storefront.support.SupplierEvents.SUPPLIER_PRODUCT_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.service.catalog.Placement;
import com.platform.storefront.support.CapturedSpans;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.SupplierEvents.ProductChange;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.context.annotation.Import;

@AutoConfigureTracing
@Import(CapturedSpans.class)
class DynamoDbTracingIT extends IntegrationTest {

    private static final String HANDLER_SPAN = "storefront receive";
    private static final String STOREFRONT_NAME = "Sunflower oil, refined, 1 l";
    private static final String DESCRIPTION = "Refined sunflower oil for frying and salads, in a 1-litre bottle.";
    private static final AttributeKey<String> RPC_SERVICE = AttributeKey.stringKey("rpc.service");
    private static final AttributeKey<String> RPC_METHOD = AttributeKey.stringKey("rpc.method");
    private static final AttributeKey<List<String>> TABLE_NAMES = AttributeKey.stringArrayKey(
            "aws.dynamodb.table_names");

    @Autowired
    private CapturedSpans spans;

    private ProductChange product;

    @BeforeEach
    void setUp() {
        product = ProductChange.newProduct(UUID.randomUUID().toString());
        when(placementAdvisor.advise(any())).thenReturn(new Placement.NewFolderPlacement(
                STOREFRONT_NAME, DESCRIPTION, Folders.ROOT_ID, List.of("Groceries")));
        spans.clear();
    }

    @Test
    void productChanged_shouldExportDynamoDbSpansWithTableAndOperationUnderHandlerSpan_whenEventHandled() {
        publishEvent(product.envelope());

        var handler = awaitHandlerSpan();

        assertThat(dynamoDbSpans())
                .allSatisfy(span -> {
                    assertThat(span.getKind()).isEqualTo(SpanKind.CLIENT);
                    assertThat(span.getTraceId()).isEqualTo(handler.getTraceId());
                    assertThat(span.getParentSpanId()).isEqualTo(handler.getSpanId());
                })
                .extracting(span -> span.getAttributes().get(RPC_METHOD), span -> span.getAttributes().get(TABLE_NAMES))
                .contains(
                        tuple("GetItem", List.of(DynamoDbTables.PRODUCTS)),
                        tuple("PutItem", List.of(DynamoDbTables.PRODUCTS)));
    }

    @Test
    void productChanged_shouldRecordNoItemValuesOnDynamoDbSpans_whenEventHandled() {
        publishEvent(product.envelope());

        awaitHandlerSpan();

        assertThat(dynamoDbSpans()).isNotEmpty()
                .flatExtracting(span -> span.getAttributes().asMap().values())
                .map(String::valueOf)
                .noneMatch(value -> value.contains(product.productId()) || value.contains(SUPPLIER_PRODUCT_NAME)
                        || value.contains(STOREFRONT_NAME) || value.contains(DESCRIPTION));
    }

    @Test
    void productChanged_shouldExportNoRootDynamoDbSpan_whenEventHandled() {
        publishEvent(product.envelope());

        awaitHandlerSpan();

        assertThat(dynamoDbSpans()).isNotEmpty()
                .allSatisfy(span -> assertThat(span.getParentSpanContext().isValid()).isTrue());
    }

    private SpanData awaitHandlerSpan() {
        awaitConsumed();
        return await().atMost(QUEUE_SETTLE_TIMEOUT)
                .until(this::handlerSpanWithProductWrite, Objects::nonNull);
    }

    private SpanData handlerSpanWithProductWrite() {
        var productWriteTraces = dynamoDbSpans().stream()
                .filter(span -> "PutItem".equals(span.getAttributes().get(RPC_METHOD)))
                .filter(span -> List.of(DynamoDbTables.PRODUCTS).equals(span.getAttributes().get(TABLE_NAMES)))
                .map(SpanData::getTraceId)
                .toList();
        return spans.finished()
                .stream()
                .filter(span -> span.getName().equals(HANDLER_SPAN))
                .filter(span -> productWriteTraces.contains(span.getTraceId()))
                .findFirst()
                .orElse(null);
    }

    private List<SpanData> dynamoDbSpans() {
        return spans.finished()
                .stream()
                .filter(span -> "DynamoDb".equals(span.getAttributes().get(RPC_SERVICE)))
                .toList();
    }
}
