package com.platform.storefront.config.aws;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.awscore.client.builder.AwsClientBuilder;
import software.amazon.awssdk.awscore.client.builder.AwsSyncClientBuilder;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;

@Component
@RequiredArgsConstructor
public class AwsClientTimeouts {

    private final AwsTimeoutProperties properties;

    public <B extends AwsClientBuilder<B, ?> & AwsSyncClientBuilder<B, ?>> B applyTo(B builder) {
        var limits = builder.overrideConfiguration()
                .toBuilder()
                .apiCallAttemptTimeout(properties.apiCallAttemptTimeout())
                .apiCallTimeout(properties.apiCallTimeout())
                .retryStrategy(retry -> retry.maxAttempts(properties.maxAttempts()))
                .build();
        return builder.overrideConfiguration(limits)
                .httpClientBuilder(Apache5HttpClient.builder().connectionTimeout(properties.connectionTimeout()));
    }
}
