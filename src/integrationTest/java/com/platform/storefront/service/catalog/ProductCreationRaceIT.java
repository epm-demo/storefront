package com.platform.storefront.service.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.payload.ProductChangedPayload;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.SupplierEvents.ProductChange;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ProductCreationRaceIT extends IntegrationTest {

    private static final int RACERS = 2;
    private static final long RACE_TIMEOUT_SECONDS = 10;
    private static final String FOLDER = "Cooking oils";

    @Autowired
    private ProductCatalogService productCatalogService;

    @Autowired
    private ProductRepository productRepository;

    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(RACERS);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    @Test
    void apply_shouldStoreOneProduct_whenSameNewProductCreatedConcurrently() throws Exception {
        var bothAdvised = new CyclicBarrier(RACERS);
        when(placementAdvisor.advise(any())).thenAnswer(invocation -> {
            bothAdvised.await(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return new Placement.NewFolderPlacement("Sunflower oil, 1 l", "Sunflower oil in a 1-litre bottle.",
                    Folders.ROOT_ID, List.of(FOLDER));
        });
        var change = payloadOf(ProductChange.newProduct(UUID.randomUUID().toString()));

        var first = executor.submit(() -> productCatalogService.apply(change));
        var second = executor.submit(() -> productCatalogService.apply(change));
        completed(first);
        completed(second);

        assertThat(tables.items(DynamoDbTables.PRODUCTS)).hasSize(1);
        assertThat(productRepository.find(change.productId().toString()))
                .map(ProductItem::getFolderId)
                .contains(FolderIds.of(Folders.ROOT_ID, FOLDER));
        assertThat(tables.items(DynamoDbTables.FOLDERS)).hasSize(1);
    }

    private ProductChangedPayload payloadOf(ProductChange change) {
        return jsonMapper.convertValue(change.payload(), ProductChangedPayload.class);
    }

    private static void completed(Future<?> racer) throws Exception {
        racer.get(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }
}
