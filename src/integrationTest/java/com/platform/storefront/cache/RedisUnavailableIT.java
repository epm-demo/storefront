package com.platform.storefront.cache;

import static com.platform.storefront.support.ItemFixtures.newClient;
import static com.platform.storefront.support.ItemFixtures.product;
import static com.platform.storefront.support.SupplierEvents.DEFAULT_PRICE_TYPE_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.event.EventDispatcher;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.repositories.FolderRepository;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.catalog.Placement;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.SupplierEvents.ProductChange;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@DirtiesContext
class RedisUnavailableIT extends IntegrationTest {

    private static final String FOLDER_ID = FolderIds.of(Folders.ROOT_ID, "Cooking oils");
    private static final String STOREFRONT_NAME = "Sunflower oil, refined, 1 l";
    private static final int CLOSED_PORT = closedPort();

    @Autowired
    private FolderRepository folderRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private EventDispatcher eventDispatcher;

    private ClientItem client;

    @DynamicPropertySource
    static void unreachableRedis(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.url", () -> "redis://127.0.0.1:" + CLOSED_PORT);
        registry.add("spring.data.redis.timeout", () -> "200ms");
        registry.add("spring.data.redis.connect-timeout", () -> "200ms");
    }

    @BeforeEach
    void setUp() {
        folderRepository.createIfAbsent(new FolderItem(FOLDER_ID, "Cooking oils", Folders.ROOT_ID));
        client = newClient(DEFAULT_PRICE_TYPE_ID);
        clientRepository.save(client);
    }

    @Test
    void redisTemplate_shouldFailToConnect_whenRedisPortClosed() {
        assertThatThrownBy(() -> redis.hasKey("storefront:probe")).isInstanceOf(RedisConnectionFailureException.class);
    }

    @Test
    void listFolderProducts_shouldServeFromDynamoDb_whenRedisUnavailable() {
        var stored = product(UUID.randomUUID().toString(), FOLDER_ID, "Olive oil");
        productRepository.createIfAbsent(stored);

        var result = get(asClient(client), "/folders/{folderId}/products", FOLDER_ID);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(StreamSupport.stream(body(result).get("items").spliterator(), false)
                .map(product -> product.get("id").asString()))
                .containsExactly(stored.getProductId());
    }

    @Test
    void productChanged_shouldSaveProduct_whenRedisUnavailable() {
        var change = ProductChange.newProduct(UUID.randomUUID().toString());
        when(placementAdvisor.advise(any())).thenReturn(
                new Placement.ExistingFolderPlacement(STOREFRONT_NAME, "Refined sunflower oil.", FOLDER_ID));

        eventDispatcher.dispatch(jsonMapper.writeValueAsString(change.envelope()));

        assertThat(productRepository.find(change.productId()))
                .map(ProductItem::getFolderId)
                .contains(FOLDER_ID);
    }

    @Test
    void readiness_shouldReturn503_whenRedisUnreachable() {
        var result = mvc.get().uri("/actuator/health/readiness").exchange();

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("DOWN");
    }

    private static int closedPort() {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException("No free local port for the unreachable Redis", e);
        }
    }
}
