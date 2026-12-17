package com.platform.storefront.config.aws;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.tracing.ParentSpanOnlyInterceptor;
import io.opentelemetry.api.OpenTelemetry;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.core.interceptor.ExecutionInterceptor;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClientBuilder;

class DynamoDbTracingConfigTest {

    private static final URI LOCAL_ENDPOINT = URI.create("http://localhost:4566");
    private static final Region REGION = Region.EU_CENTRAL_1;
    private static final Duration ATTEMPT_TIMEOUT = Duration.ofMillis(1500);
    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(4);
    private static final int MAX_ATTEMPTS = 3;

    private final AwsClientTimeouts timeouts = new AwsClientTimeouts(new AwsTimeoutProperties(Duration.ofSeconds(1),
            Duration.ofSeconds(2), ATTEMPT_TIMEOUT, CALL_TIMEOUT, MAX_ATTEMPTS, Duration.ofSeconds(30),
            Duration.ofSeconds(60)));
    private final DynamoDbTracingConfig config = new DynamoDbTracingConfig();

    @Test
    void dynamoDbClientTracing_shouldRegisterParentSpanOnlyInterceptor_whenCustomizingClient() {
        var builder = DynamoDbClient.builder();

        config.dynamoDbClientTracing(OpenTelemetry.noop()).customize(builder);

        assertThat(builder.overrideConfiguration().executionInterceptors())
                .singleElement()
                .isInstanceOf(ParentSpanOnlyInterceptor.class);
    }

    @Test
    void dynamoDbClientTracing_shouldKeepInterceptorsAlreadyRegistered_whenCustomizingClient() {
        ExecutionInterceptor existing = new ExecutionInterceptor() {};
        var builder = DynamoDbClient.builder()
                .overrideConfiguration(ClientOverrideConfiguration.builder().addExecutionInterceptor(existing).build());

        config.dynamoDbClientTracing(OpenTelemetry.noop()).customize(builder);

        assertThat(builder.overrideConfiguration().executionInterceptors())
                .hasSize(2)
                .first()
                .isSameAs(existing);
    }

    @Test
    void applyTo_shouldKeepTracingInterceptor_whenTimeoutsAppliedAfterTracing() {
        var builder = DynamoDbClient.builder();
        config.dynamoDbClientTracing(OpenTelemetry.noop()).customize(builder);

        timeouts.applyTo(builder);

        assertThat(builder.overrideConfiguration().executionInterceptors())
                .singleElement()
                .isInstanceOf(ParentSpanOnlyInterceptor.class);
    }

    @Test
    void dynamoDbClientTracing_shouldKeepLocalEndpointAndRegion_whenClientIsBuilt() {
        var builder = clientBuilder();

        config.dynamoDbClientTracing(OpenTelemetry.noop()).customize(builder);

        try (var client = builder.build()) {
            var configuration = client.serviceClientConfiguration();
            assertThat(configuration.endpointOverride()).contains(LOCAL_ENDPOINT);
            assertThat(configuration.region()).isEqualTo(REGION);
        }
    }

    @Test
    void dynamoDbClientTracing_shouldKeepTimeoutsAndRetriesOnBuiltClient_whenAppliedAfterTimeouts() {
        var builder = timeouts.applyTo(clientBuilder());

        config.dynamoDbClientTracing(OpenTelemetry.noop()).customize(builder);

        try (var client = builder.build()) {
            var overrides = client.serviceClientConfiguration().overrideConfiguration();
            assertThat(overrides.executionInterceptors()).hasAtLeastOneElementOfType(ParentSpanOnlyInterceptor.class);
            assertTimeoutsKept(overrides);
        }
    }

    private static DynamoDbClientBuilder clientBuilder() {
        return DynamoDbClient.builder()
                .endpointOverride(LOCAL_ENDPOINT)
                .region(REGION)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")));
    }

    private static void assertTimeoutsKept(ClientOverrideConfiguration overrides) {
        assertThat(overrides.apiCallAttemptTimeout()).contains(ATTEMPT_TIMEOUT);
        assertThat(overrides.apiCallTimeout()).contains(CALL_TIMEOUT);
        assertThat(overrides.retryStrategy()).hasValueSatisfying(
                strategy -> assertThat(strategy.maxAttempts()).isEqualTo(MAX_ATTEMPTS));
    }
}
