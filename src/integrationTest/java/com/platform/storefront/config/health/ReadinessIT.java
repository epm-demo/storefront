package com.platform.storefront.config.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

class ReadinessIT extends IntegrationTest {

    static final String READINESS_PATH = "/actuator/health/readiness";

    @Test
    void readiness_shouldReturn200WithoutToken_whenRedisAndDynamoDbAnswer() {
        var result = mvc.get().uri(READINESS_PATH).exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("UP");
    }

    @Test
    void readiness_shouldHideComponentsAndDetails_whenCalledWithoutToken() {
        var body = body(mvc.get().uri(READINESS_PATH).exchange());

        assertThat(body.has("components")).isFalse();
        assertThat(body.has("details")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/actuator",
            "/actuator/health",
            "/actuator/health/liveness",
            "/actuator/health/redis",
            "/actuator/health/readiness/redisPing",
            "/actuator/info",
            "/actuator/env"
    })
    void otherActuatorPath_shouldReturn401_whenTokenMissing(String path) {
        var result = mvc.get().uri(path).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/actuator",
            "/actuator/health",
            "/actuator/health/liveness",
            "/actuator/health/redis",
            "/actuator/health/readiness/redisPing",
            "/actuator/info",
            "/actuator/env"
    })
    void otherActuatorPath_shouldReturn403_whenTokenValid(String path) {
        var result = get(asSubject(UUID.randomUUID().toString()), path);

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void readiness_shouldReturn401_whenMethodIsNotGet() {
        var result = mvc.post().uri(READINESS_PATH).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
