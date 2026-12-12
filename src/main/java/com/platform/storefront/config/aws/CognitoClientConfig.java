package com.platform.storefront.config.aws;

import io.awspring.cloud.autoconfigure.core.AwsClientBuilderConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;

@Configuration
public class CognitoClientConfig {

    @Bean
    public CognitoIdentityProviderClient cognitoIdentityProviderClient(AwsClientBuilderConfigurer configurer,
            AwsClientTimeouts timeouts) {
        return timeouts.applyTo(configurer.configure(CognitoIdentityProviderClient.builder())).build();
    }
}
