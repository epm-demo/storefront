package com.platform.storefront.support;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;

public final class RedisStore {

    private static final RedisStore INSTANCE = new RedisStore();

    private final RedisClient client;

    private RedisStore() {
        client = RedisClient.create(RedisURI.create(TestContainers.redisHost(), TestContainers.redisPort()));
    }

    public static RedisStore instance() {
        return INSTANCE;
    }

    public void flushAll() {
        try (var connection = client.connect()) {
            connection.sync().flushall();
        }
    }
}
