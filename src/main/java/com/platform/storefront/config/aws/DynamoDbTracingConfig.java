package com.platform.storefront.config.aws;

import com.platform.storefront.tracing.ParentSpanOnlyInterceptor;
import io.awspring.cloud.autoconfigure.dynamodb.DynamoDbClientCustomizer;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.awssdk.v2_2.AwsSdkTelemetry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DynamoDbTracingConfig {

    @Bean
    public DynamoDbClientCustomizer dynamoDbClientTracing(OpenTelemetry openTelemetry) {
        var tracing = new ParentSpanOnlyInterceptor(AwsSdkTelemetry.create(openTelemetry).createExecutionInterceptor());
        return builder -> builder.overrideConfiguration(
                builder.overrideConfiguration().toBuilder().addExecutionInterceptor(tracing).build());
    }
}
