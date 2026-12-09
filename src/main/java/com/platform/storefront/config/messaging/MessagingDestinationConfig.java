package com.platform.storefront.config.messaging;

import com.platform.storefront.config.AwsProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.Topic;

@Configuration
public class MessagingDestinationConfig {

    @Bean
    @ConditionalOnBooleanProperty("storefront.outbox.enabled")
    public SnsTopic snsTopic(SnsClient snsClient, AwsProperties properties) {
        if (StringUtils.hasText(properties.topicArn())) {
            return new SnsTopic(properties.topicArn());
        }
        return new SnsTopic(findTopicArnByName(snsClient, properties.topicName()));
    }

    private static String findTopicArnByName(SnsClient snsClient, String topicName) {
        var arnSuffix = ":" + topicName;
        return snsClient.listTopicsPaginator()
                .topics()
                .stream()
                .map(Topic::topicArn)
                .filter(arn -> arn.endsWith(arnSuffix))
                .findFirst()
                .orElseThrow(() -> new MessagingDestinationNotFoundException("SNS topic " + topicName + " not found"));
    }
}
