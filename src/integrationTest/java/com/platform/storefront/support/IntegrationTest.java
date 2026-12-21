package com.platform.storefront.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import com.github.benmanes.caffeine.cache.Cache;
import com.platform.storefront.cache.FolderTreeCache;
import com.platform.storefront.cache.MissingFolderCache;
import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.service.catalog.ProductPlacementAdvisor;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "storefront.security.jwk-set-uri=${storefront.security.issuer-uri}/.well-known/jwks.json")
@AutoConfigureMockMvc
public abstract class IntegrationTest {

    protected static final Duration QUEUE_SETTLE_TIMEOUT = Duration.ofSeconds(15);
    protected static final Duration DEAD_LETTER_TIMEOUT = Duration.ofSeconds(30);
    protected static final String STOREFRONT_DLQ = MessageBus.deadLetterQueue(MessageBus.STOREFRONT_QUEUE);

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected JsonMapper jsonMapper;

    @Autowired
    protected StringRedisTemplate redis;

    @MockitoBean
    protected ProductPlacementAdvisor placementAdvisor;

    @Autowired
    private FolderTreeCache folderTreeCache;

    @Autowired
    private MissingFolderCache missingFolderCache;

    protected final MessageBus bus = MessageBus.instance();

    protected final DynamoDbTables tables = DynamoDbTables.instance();

    protected final CognitoFixture cognito = CognitoFixture.instance();

    private final RedisStore redisStore = RedisStore.instance();

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        MessageBus.instance();
        DynamoDbTables.instance();
        var poolId = CognitoFixture.instance().poolId();
        var issuerUri = TestContainers.motoEndpoint() + "/" + poolId;
        registry.add("spring.cloud.aws.endpoint", TestContainers::motoEndpoint);
        registry.add("spring.cloud.aws.region.static", () -> TestContainers.AWS_REGION);
        registry.add("spring.cloud.aws.credentials.access-key", () -> TestContainers.AWS_ACCESS_KEY);
        registry.add("spring.cloud.aws.credentials.secret-key", () -> TestContainers.AWS_SECRET_KEY);
        registry.add("spring.cloud.aws.sqs.listener.poll-timeout", () -> "1s");
        registry.add("spring.data.redis.host", TestContainers::redisHost);
        registry.add("spring.data.redis.port", TestContainers::redisPort);
        registry.add("storefront.aws.topic-arn", () -> "");
        registry.add("storefront.aws.topic-name", () -> MessageBus.TOPIC_NAME);
        registry.add("storefront.aws.queue-name", () -> MessageBus.STOREFRONT_QUEUE);
        registry.add("storefront.dynamodb.tables.folders", () -> DynamoDbTables.FOLDERS);
        registry.add("storefront.dynamodb.tables.products", () -> DynamoDbTables.PRODUCTS);
        registry.add("storefront.dynamodb.tables.clients", () -> DynamoDbTables.CLIENTS);
        registry.add("storefront.dynamodb.tables.orders", () -> DynamoDbTables.ORDERS);
        registry.add("storefront.dynamodb.tables.outbox", () -> DynamoDbTables.OUTBOX);
        registry.add("storefront.cognito.user-pool-id", () -> poolId);
        registry.add("storefront.security.issuer-uri", () -> issuerUri);
        registry.add("storefront.outbox.enabled", () -> "true");
        registry.add("storefront.outbox.poll-interval", () -> "1h");
        registry.add("storefront.consumer.enabled", () -> "true");
    }

    @BeforeEach
    void resetState() {
        bus.drainAll();
        await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> bus.isDrained(MessageBus.STOREFRONT_QUEUE));
        tables.truncate();
        redisStore.flushAll();
        clearFolderTreeCache();
        missingFolderCache.invalidate();
        cognito.deleteAllUsers();
    }

    protected static RequestPostProcessor asSubject(String subjectId) {
        return jwt().jwt(token -> token.subject(subjectId));
    }

    protected static RequestPostProcessor asClient(ClientItem client) {
        return asSubject(client.getSubjectId());
    }

    protected MvcTestResult get(RequestPostProcessor caller, String uri, Object... uriVariables) {
        return mvc.get()
                .uri(uri, uriVariables)
                .with(caller)
                .exchange();
    }

    protected MvcTestResult post(RequestPostProcessor caller, Map<String, ?> body, String uri,
            Object... uriVariables) {
        return mvc.post()
                .uri(uri, uriVariables)
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body))
                .exchange();
    }

    protected JsonNode body(MvcTestResult result) {
        try {
            return jsonMapper.readTree(result.getResponse().getContentAsString());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("Response body is not readable", e);
        }
    }

    protected String publishEvent(Map<String, Object> envelope) {
        var body = jsonMapper.writeValueAsString(envelope);
        bus.publish(envelope.get("eventType").toString(), body);
        return body;
    }

    protected void awaitConsumed() {
        await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> bus.isDrained(MessageBus.STOREFRONT_QUEUE));
        assertThat(bus.isDrained(STOREFRONT_DLQ)).as("storefront dead-letter queue is empty").isTrue();
    }

    protected List<Message> awaitDeadLettered() {
        return await()
                .atMost(DEAD_LETTER_TIMEOUT)
                .until(() -> bus.receiveAll(STOREFRONT_DLQ), messages -> !messages.isEmpty());
    }

    protected List<Message> awaitMessages(String queueName) {
        return await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> bus.receiveAll(queueName), messages -> !messages.isEmpty());
    }

    protected JsonNode json(String content) {
        return jsonMapper.readTree(content);
    }

    private void clearFolderTreeCache() {
        var cache = (Cache<?, ?>) ReflectionTestUtils.getField(folderTreeCache, "cache");
        Objects.requireNonNull(cache, "FolderTreeCache has no Caffeine cache field").invalidateAll();
    }
}
