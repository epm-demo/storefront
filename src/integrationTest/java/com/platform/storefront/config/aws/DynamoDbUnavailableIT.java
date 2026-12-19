package com.platform.storefront.config.aws;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.support.IntegrationTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@DirtiesContext
class DynamoDbUnavailableIT extends IntegrationTest {

    private static final int CLOSED_PORT = closedPort();
    private static final Duration RESPONSE_BOUND = Duration.ofSeconds(10);
    private static final String UNAVAILABLE_DETAIL = "A service the storefront depends on is unavailable. Try again later.";

    @DynamicPropertySource
    static void unreachableDynamoDb(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.aws.dynamodb.endpoint", () -> "http://127.0.0.1:" + CLOSED_PORT);
    }

    @Test
    void listFolders_shouldAnswer503Problem_whenCallerLookupCannotReachDynamoDb() {
        var started = System.nanoTime();

        var result = get(asSubject(UUID.randomUUID().toString()), "/folders");

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(RESPONSE_BOUND);
        assertServiceUnavailableProblem(result);
    }

    @Test
    void requestReport_shouldAnswer503Problem_whenDynamoDbUnreachable() {
        var body = Map.of("reportType", "sales-by-product", "from", "2026-11-01", "to", "2026-11-30");

        var result = post(asSubject(UUID.randomUUID().toString()), body, "/reports");

        assertServiceUnavailableProblem(result);
    }

    private void assertServiceUnavailableProblem(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result.getResponse().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(body(result).get("detail").asString()).isEqualTo(UNAVAILABLE_DETAIL);
    }

    @Test
    void readiness_shouldReturn503WithinBound_whenDynamoDbUnreachable() {
        var started = System.nanoTime();

        var result = mvc.get().uri("/actuator/health/readiness").exchange();

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(RESPONSE_BOUND);
        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("DOWN");
    }

    private static int closedPort() {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException("No free local port for the unreachable DynamoDB", e);
        }
    }
}
