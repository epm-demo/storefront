package com.platform.storefront.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

class CachePropertiesTest {

    private static final String JITTER_PROPERTY = "storefront.cache.product-page-ttl-jitter";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(PropertiesConfiguration.class)
            .withInitializer(new ConfigDataApplicationContextInitializer());

    @Test
    void bind_shouldDefaultJitterToTenPercent_whenApplicationYamlLoaded() {
        runner.run(context -> assertThat(context.getBean(CacheProperties.class).productPageTtlJitter())
                .isEqualTo(0.1));
    }

    @Test
    void bind_shouldDefaultJitterToTenPercent_whenPropertyMissing() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
                .withUserConfiguration(PropertiesConfiguration.class)
                .withPropertyValues(
                        "storefront.cache.folder-tree-ttl=1m",
                        "storefront.cache.client-ttl=1m",
                        "storefront.cache.product-page-ttl=1m")
                .run(context -> assertThat(context.getBean(CacheProperties.class).productPageTtlJitter())
                        .isEqualTo(0.1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.5"})
    void bind_shouldAcceptJitter_whenWithinBounds(String jitter) {
        runner.withPropertyValues(JITTER_PROPERTY + "=" + jitter)
                .run(context -> assertThat(context.getBean(CacheProperties.class).productPageTtlJitter())
                        .isEqualTo(Double.parseDouble(jitter)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.01", "0.51", "1"})
    void bind_shouldFailStartup_whenJitterOutOfBounds(String jitter) {
        runner.withPropertyValues(JITTER_PROPERTY + "=" + jitter)
                .run(context -> assertThat(context).hasFailed()
                        .getFailure()
                        .hasStackTraceContaining("productPageTtlJitter"));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(CacheProperties.class)
    static class PropertiesConfiguration {}
}
