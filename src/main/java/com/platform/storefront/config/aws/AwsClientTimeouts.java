package com.platform.storefront.config.aws;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.awscore.client.builder.AwsAsyncClientBuilder;
import software.amazon.awssdk.awscore.client.builder.AwsClientBuilder;
import software.amazon.awssdk.awscore.client.builder.AwsSyncClientBuilder;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.http.nio.netty.NettyNioAsyncHttpClient;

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
                .httpClientBuilder(Apache5HttpClient.builder()
                        .connectionTimeout(properties.connectionTimeout())
                        .socketTimeout(properties.socketTimeout()));
    }

    public <B extends AwsClientBuilder<B, ?> & AwsAsyncClientBuilder<B, ?>> B applyToLongPoll(B builder) {
        var limits = builder.overrideConfiguration()
                .toBuilder()
                .apiCallAttemptTimeout(properties.queueApiCallAttemptTimeout())
                .apiCallTimeout(properties.queueApiCallTimeout())
                .build();
        return builder.overrideConfiguration(limits)
                .httpClientBuilder(NettyNioAsyncHttpClient.builder().connectionTimeout(properties.connectionTimeout()));
    }
}
