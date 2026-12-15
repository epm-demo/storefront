package com.platform.storefront.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class CognitoPropertiesTest {

    private static final String USER_POOL_ID_PROPERTY = "storefront.cognito.user-pool-id";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(PropertiesConfiguration.class);

    @Test
    void bind_shouldFailStartup_whenUserPoolIdIsMissingFromApplicationYaml() {
        runner.withInitializer(new ConfigDataApplicationContextInitializer())
                .run(CognitoPropertiesTest::assertFailedOnUserPoolId);
    }

    @Test
    void bind_shouldFailStartup_whenUserPoolIdIsUnresolvedPlaceholder() {
        runner.withPropertyValues(USER_POOL_ID_PROPERTY + "=${STOREFRONT_COGNITO_USER_POOL_ID}")
                .run(CognitoPropertiesTest::assertFailedOnUserPoolId);
    }

    @Test
    void bind_shouldFailStartup_whenUserPoolIdIsBlank() {
        runner.withPropertyValues(USER_POOL_ID_PROPERTY + "=")
                .run(CognitoPropertiesTest::assertFailedOnUserPoolId);
    }

    @Test
    void bind_shouldExposeUserPoolId_whenValueIsResolved() {
        runner.withPropertyValues(USER_POOL_ID_PROPERTY + "=us-east-1_abc123")
                .run(context -> assertThat(context.getBean(CognitoProperties.class).userPoolId())
                        .isEqualTo("us-east-1_abc123"));
    }

    private static void assertFailedOnUserPoolId(AssertableApplicationContext context) {
        assertThat(context).hasFailed().getFailure().hasStackTraceContaining("userPoolId");
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(CognitoProperties.class)
    static class PropertiesConfiguration {}
}
