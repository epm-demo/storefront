package com.platform.storefront.config.aws;

import io.awspring.cloud.autoconfigure.dynamodb.DynamoDbClientCustomizer;
import io.awspring.cloud.autoconfigure.sns.SnsClientCustomizer;
import io.awspring.cloud.autoconfigure.sqs.SqsAsyncClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AwsClientTimeoutConfig {

    @Bean
    public DynamoDbClientCustomizer dynamoDbClientTimeouts(AwsClientTimeouts timeouts) {
        return timeouts::applyTo;
    }

    @Bean
    public SnsClientCustomizer snsClientTimeouts(AwsClientTimeouts timeouts) {
        return timeouts::applyTo;
    }

    @Bean
    public SqsAsyncClientCustomizer sqsClientTimeouts(AwsClientTimeouts timeouts) {
        return timeouts::applyToLongPoll;
    }
}
