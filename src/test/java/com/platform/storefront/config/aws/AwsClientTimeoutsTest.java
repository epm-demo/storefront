package com.platform.storefront.config.aws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

class AwsClientTimeoutsTest {

    private static final Duration SHORT = Duration.ofMillis(300);
    private static final Duration LONG = Duration.ofSeconds(10);

    private SilentServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = new SilentServer();
    }

    @AfterEach
    void stopServer() throws IOException {
        server.close();
    }

    @Test
    void applyTo_shouldStopEachAttemptAndRetryOnce_whenServiceNeverAnswers() throws IOException {
        var client = clientWith(properties(SHORT, SHORT, LONG, 2));
        var started = System.nanoTime();

        assertThatThrownBy(client::listTables).isInstanceOf(ApiCallAttemptTimeoutException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
        assertThat(server.connectionsMade()).isEqualTo(2);
    }

    @Test
    void applyTo_shouldStopWholeCall_whenCallTimeoutIsShorterThanAttempts() throws IOException {
        var client = clientWith(properties(SHORT, LONG, SHORT, 3));
        var started = System.nanoTime();

        assertThatThrownBy(client::listTables).isInstanceOf(ApiCallTimeoutException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
        assertThat(server.connectionsMade()).isEqualTo(1);
    }

    @Test
    void applyTo_shouldFailOnSocketTimeout_whenServiceAcceptsButNeverAnswers() throws IOException {
        var client = clientWith(new AwsTimeoutProperties(LONG, SHORT, LONG, LONG, 1, LONG, LONG));
        var started = System.nanoTime();

        assertThatThrownBy(client::listTables).hasRootCauseInstanceOf(SocketTimeoutException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
    }

    private static AwsTimeoutProperties properties(Duration connection, Duration attempt, Duration call, int attempts) {
        return new AwsTimeoutProperties(connection, LONG, attempt, call, attempts, LONG, LONG);
    }

    private DynamoDbClient clientWith(AwsTimeoutProperties properties) {
        var builder = DynamoDbClient.builder()
                .endpointOverride(URI.create("http://127.0.0.1:" + server.port()))
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")));
        return new AwsClientTimeouts(properties).applyTo(builder).build();
    }

    private static final class SilentServer implements AutoCloseable {

        private static final int DRAIN_WAIT_MILLIS = 200;

        private final ServerSocket socket = new ServerSocket(0);

        private SilentServer() throws IOException {}

        private int port() {
            return socket.getLocalPort();
        }

        private int connectionsMade() throws IOException {
            socket.setSoTimeout(DRAIN_WAIT_MILLIS);
            var connections = 0;
            try {
                while (true) {
                    socket.accept().close();
                    connections++;
                }
            } catch (SocketTimeoutException noMoreQueued) {
                return connections;
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
