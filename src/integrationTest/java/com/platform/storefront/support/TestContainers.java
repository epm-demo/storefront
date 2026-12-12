package com.platform.storefront.support;

import java.net.URI;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.lifecycle.Startables;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.awscore.client.builder.AwsClientBuilder;
import software.amazon.awssdk.regions.Region;

final class TestContainers {

    static final String AWS_REGION = "us-east-1";
    static final String AWS_ACCESS_KEY = "test";
    static final String AWS_SECRET_KEY = "test";

    private static final int MOTO_PORT = 5000;
    private static final int REDIS_PORT = 6379;

    static final GenericContainer<?> MOTO = new GenericContainer<>("motoserver/moto:5.2.7")
            .withExposedPorts(MOTO_PORT)
            .withEnv("MOTO_COGNITO_IDP_USER_POOL_ID_STRATEGY", "HASH")
            .waitingFor(Wait.forHttp("/moto-api/").forPort(MOTO_PORT).forStatusCode(200));

    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8-alpine")
            .withExposedPorts(REDIS_PORT)
            .waitingFor(Wait.forListeningPort());

    static {
        Startables.deepStart(MOTO, REDIS).join();
    }

    private TestContainers() {}

    static String motoEndpoint() {
        return "http://" + MOTO.getHost() + ":" + MOTO.getMappedPort(MOTO_PORT);
    }

    static String redisHost() {
        return REDIS.getHost();
    }

    static int redisPort() {
        return REDIS.getMappedPort(REDIS_PORT);
    }

    static <B extends AwsClientBuilder<B, C>, C> C awsClient(B builder) {
        return builder.endpointOverride(URI.create(motoEndpoint()))
                .region(Region.of(AWS_REGION))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(AWS_ACCESS_KEY, AWS_SECRET_KEY)))
                .build();
    }
}
