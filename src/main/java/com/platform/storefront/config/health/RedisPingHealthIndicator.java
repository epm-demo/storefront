package com.platform.storefront.config.health;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class RedisPingHealthIndicator extends AbstractHealthIndicator {

    private final RedisConnectionFactory connectionFactory;

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        try (var connection = connectionFactory.getConnection()) {
            connection.ping();
        }
        builder.up();
    }
}
