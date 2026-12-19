package com.platform.storefront.config.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;

class RedisPingHealthIndicatorTest {

    private final RedisConnectionFactory connectionFactory = mock(RedisConnectionFactory.class);
    private final RedisConnection connection = mock(RedisConnection.class);
    private final RedisPingHealthIndicator indicator = new RedisPingHealthIndicator(connectionFactory);

    @BeforeEach
    void openConnection() {
        when(connectionFactory.getConnection()).thenReturn(connection);
    }

    @Test
    void health_shouldBeUpAndCloseConnection_whenRedisAnswersPing() {
        when(connection.ping()).thenReturn("PONG");

        var health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        verify(connection).close();
    }

    @Test
    void health_shouldBeDown_whenPingFails() {
        when(connection.ping()).thenThrow(new RedisConnectionFailureException("Unable to connect to Redis"));

        var health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        verify(connection).close();
    }

    @Test
    void health_shouldBeDown_whenConnectionCannotBeOpened() {
        when(connectionFactory.getConnection()).thenThrow(new RedisConnectionFailureException("Unable to connect"));

        var health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
    }
}
