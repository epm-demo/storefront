package com.platform.storefront.tracing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.storefront.config.aws.DynamoDbTracingConfig;
import com.platform.storefront.fixture.FakeAwsEndpoint;
import com.platform.storefront.fixture.RecordedSpans;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ResourceNotFoundException;

class ParentSpanOnlyInterceptorAwsSdkTest {

    private static final String TABLE = "storefront-clients";
    private static final String KEY_VALUE = "client-7f3a91";
    private static final String ITEM_VALUE = "buyer@example.com";
    private static final AttributeKey<List<String>> TABLE_NAMES = AttributeKey.stringArrayKey(
            "aws.dynamodb.table_names");
    private static final AttributeKey<String> RPC_METHOD = AttributeKey.stringKey("rpc.method");
    private static final String XRAY_TRACE_HEADER = "X-Amzn-Trace-Id";
    private static final String NOT_FOUND_BODY = """
            {"__type":"com.amazonaws.dynamodb.v20120810#ResourceNotFoundException",\
            "message":"Requested resource not found"}""";

    private final RecordedSpans spans = new RecordedSpans();

    private FakeAwsEndpoint endpoint;
    private DynamoDbClient client;

    @BeforeEach
    void setUp() throws IOException {
        endpoint = new FakeAwsEndpoint();
        var builder = DynamoDbClient.builder()
                .endpointOverride(endpoint.uri())
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .httpClientBuilder(Apache5HttpClient.builder())
                .overrideConfiguration(config -> config.retryStrategy(retry -> retry.maxAttempts(1)));
        new DynamoDbTracingConfig().dynamoDbClientTracing(spans.openTelemetry()).customize(builder);
        client = builder.build();
    }

    @AfterEach
    void tearDown() {
        client.close();
        endpoint.close();
    }

    @Test
    void getItem_shouldExportNoSpan_whenNoParentSpanIsCurrent() {
        getItem();

        assertThat(spans.finished()).isEmpty();
    }

    @Test
    void getItem_shouldSendNoXrayTraceHeader_whenNoParentSpanIsCurrent() {
        getItem();

        assertThat(endpoint.receivedHeaders()).singleElement()
                .satisfies(headers -> assertThat(headers.containsKey(XRAY_TRACE_HEADER)).isFalse());
    }

    @Test
    void getItem_shouldExportClientSpanWithTableAndOperationUnderParent_whenParentSpanIsCurrent() {
        var parent = spans.startParent();
        try (var ignored = parent.makeCurrent()) {
            getItem();
        } finally {
            parent.end();
        }

        assertThat(sdkSpans()).singleElement().satisfies(span -> {
            assertThat(span.getKind()).isEqualTo(SpanKind.CLIENT);
            assertThat(span.getParentSpanId()).isEqualTo(parent.getSpanContext().getSpanId());
            assertThat(span.getAttributes().get(TABLE_NAMES)).containsExactly(TABLE);
            assertThat(span.getAttributes().get(RPC_METHOD)).isEqualTo("GetItem");
        });
    }

    @Test
    void getItem_shouldSendXrayTraceHeaderOfParentTrace_whenParentSpanIsCurrent() {
        var parent = spans.startParent();
        try (var ignored = parent.makeCurrent()) {
            getItem();
        } finally {
            parent.end();
        }

        assertThat(endpoint.receivedHeaders()).singleElement()
                .satisfies(headers -> assertThat(headers.getFirst(XRAY_TRACE_HEADER))
                        .contains(parent.getSpanContext().getTraceId().substring(8)));
    }

    @Test
    void putItem_shouldRecordNoItemValuesOnSpan_whenParentSpanIsCurrent() {
        var parent = spans.startParent();
        try (var ignored = parent.makeCurrent()) {
            client.putItem(request -> request.tableName(TABLE)
                    .item(Map.of("clientId", AttributeValue.fromS(KEY_VALUE), "email",
                            AttributeValue.fromS(ITEM_VALUE))));
        } finally {
            parent.end();
        }

        assertThat(sdkSpans()).singleElement().satisfies(span -> {
            assertThat(span.getAttributes().get(RPC_METHOD)).isEqualTo("PutItem");
            assertThat(span.getAttributes().asMap().values()).map(String::valueOf)
                    .noneMatch(value -> value.contains(KEY_VALUE) || value.contains(ITEM_VALUE));
        });
    }

    @Test
    void getItem_shouldThrowServiceErrorAndExportNoSpan_whenServiceFailsWithoutParentSpan() {
        endpoint.answerWith(400, NOT_FOUND_BODY);

        assertThatThrownBy(this::getItem).isInstanceOf(ResourceNotFoundException.class);

        assertThat(spans.finished()).isEmpty();
    }

    @Test
    void getItem_shouldExportErrorSpanUnderParent_whenServiceFailsUnderParentSpan() {
        endpoint.answerWith(400, NOT_FOUND_BODY);
        var parent = spans.startParent();
        try (var ignored = parent.makeCurrent()) {
            assertThatThrownBy(this::getItem).isInstanceOf(ResourceNotFoundException.class);
        } finally {
            parent.end();
        }

        assertThat(sdkSpans()).singleElement().satisfies(span -> {
            assertThat(span.getParentSpanId()).isEqualTo(parent.getSpanContext().getSpanId());
            assertThat(span.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        });
    }

    private void getItem() {
        client.getItem(request -> request.tableName(TABLE).key(Map.of("clientId", AttributeValue.fromS(KEY_VALUE))));
    }

    private List<SpanData> sdkSpans() {
        return spans.finished().stream().filter(span -> !span.getName().equals("parent")).toList();
    }
}
