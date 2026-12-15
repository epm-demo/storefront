package com.platform.storefront.event;

import static com.platform.storefront.support.SupplierEvents.BOX_UNIT_ID;
import static com.platform.storefront.support.SupplierEvents.DEFAULT_PRICE_TYPE_ID;
import static com.platform.storefront.support.SupplierEvents.PRODUCT_CHANGED;
import static com.platform.storefront.support.SupplierEvents.SUPPLIER_CATEGORY_NAME;
import static com.platform.storefront.support.SupplierEvents.SUPPLIER_PRODUCT_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.cache.CachedPage;
import com.platform.storefront.cache.CachedFolder;
import com.platform.storefront.cache.FolderTreeCache;
import com.platform.storefront.cache.PageLookup;
import com.platform.storefront.cache.ProductPageCache;
import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.repositories.FolderRepository;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.catalog.Placement;
import com.platform.storefront.service.catalog.PlacementRequest;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.SupplierEvents.ProductChange;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;

class ProductChangedConsumerIT extends IntegrationTest {

    private static final String STOREFRONT_NAME = "Sunflower oil, refined, 1 l";
    private static final String DESCRIPTION = "Refined sunflower oil for frying and salads, in a 1-litre bottle.";
    private static final String TOP_FOLDER = "Groceries";
    private static final String LEAF_FOLDER = "Cooking oils";
    private static final String TOP_FOLDER_ID = FolderIds.of(Folders.ROOT_ID, TOP_FOLDER);
    private static final String LEAF_FOLDER_ID = FolderIds.of(TOP_FOLDER_ID, LEAF_FOLDER);
    private static final int PAGE_LIMIT = 20;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private FolderRepository folderRepository;

    @Autowired
    private ProductPageCache productPageCache;

    @Autowired
    private FolderTreeCache folderTreeCache;

    private ProductChange newProduct;

    @BeforeEach
    void setUp() {
        newProduct = ProductChange.newProduct(UUID.randomUUID().toString());
        when(placementAdvisor.advise(any())).thenReturn(new Placement.NewFolderPlacement(
                STOREFRONT_NAME, DESCRIPTION, Folders.ROOT_ID, List.of(TOP_FOLDER, LEAF_FOLDER)));
    }

    @Test
    void productChanged_shouldCreateFolderAndProductWithGeneratedName_whenProductIsNew() {
        publishEvent(newProduct.envelope());

        var stored = awaitProductVersion(newProduct.productVersion());

        assertThat(stored)
                .extracting(ProductItem::getOriginalName, ProductItem::getStorefrontName, ProductItem::getDescription,
                        ProductItem::getFolderId, ProductItem::getBrowseFolderId, ProductItem::getBrowseName)
                .containsExactly(SUPPLIER_PRODUCT_NAME, STOREFRONT_NAME, DESCRIPTION, LEAF_FOLDER_ID, LEAF_FOLDER_ID,
                        STOREFRONT_NAME.toLowerCase(Locale.ROOT));
        assertThat(folderRepository.findAll())
                .extracting(FolderItem::getFolderId, FolderItem::getName, FolderItem::getParentId)
                .containsExactlyInAnyOrder(
                        tuple(TOP_FOLDER_ID, TOP_FOLDER, Folders.ROOT_ID),
                        tuple(LEAF_FOLDER_ID, LEAF_FOLDER, TOP_FOLDER_ID));
        var request = ArgumentCaptor.forClass(PlacementRequest.class);
        verify(placementAdvisor).advise(request.capture());
        assertThat(request.getValue())
                .extracting(PlacementRequest::productName, PlacementRequest::categoryName)
                .containsExactly(SUPPLIER_PRODUCT_NAME, SUPPLIER_CATEGORY_NAME);
    }

    @Test
    void productChanged_shouldInvalidateFolderTreeCache_whenNewFolderCreated() {
        var staleTree = List.of(new CachedFolder(UUID.randomUUID(), "Stale", List.of()));
        folderTreeCache.getOrLoad(() -> staleTree);

        publishEvent(newProduct.envelope());
        awaitProductVersion(newProduct.productVersion());

        var reloaded = List.of(new CachedFolder(UUID.randomUUID(), "Reloaded", List.of()));
        assertThat(folderTreeCache.getOrLoad(() -> reloaded)).isEqualTo(reloaded);
    }

    @Test
    void productChanged_shouldEvictFolderPages_whenRedeliveredVersionIsNotNewer() {
        publishEvent(newProduct.envelope());
        awaitProductVersion(newProduct.productVersion());
        awaitConsumed();
        productPageCache.put(LEAF_FOLDER_ID, PAGE_LIMIT, Optional.empty(), new CachedPage(List.of(), Optional.empty()));

        publishEvent(newProduct.envelope());

        await().atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> productPageCache.lookup(LEAF_FOLDER_ID, PAGE_LIMIT,
                        Optional.empty()) instanceof PageLookup.Miss);
    }

    @Test
    void productChanged_shouldUpdatePricesWithoutAiCall_whenProductKnownAndVersionNewer() {
        publishEvent(newProduct.envelope());
        var created = awaitProductVersion(newProduct.productVersion());
        var update = newProduct.withVersion(2).withDefaultPrice("900.00").withBoxCoefficient("6");

        publishEvent(update.envelope());

        var updated = awaitProductVersion(update.productVersion());
        assertThat(updated)
                .extracting(ProductItem::getStorefrontName, ProductItem::getDescription, ProductItem::getFolderId)
                .containsExactly(created.getStorefrontName(), created.getDescription(), created.getFolderId());
        assertThat(updated.getPrices()).contains(new PriceItem(DEFAULT_PRICE_TYPE_ID, "900.00", true));
        assertThat(updated.getUnits()).contains(new UnitItem(BOX_UNIT_ID, "box", "6", false));
        verify(placementAdvisor).advise(any());
    }

    @Test
    void productChanged_shouldIgnoreEvent_whenVersionOlder() {
        var current = newProduct.withVersion(5);
        publishEvent(current.envelope());
        var stored = awaitProductVersion(current.productVersion());

        publishEvent(current.withVersion(3).withDefaultPrice("1.00").envelope());

        awaitConsumed();
        assertThat(productRepository.find(newProduct.productId())).contains(stored);
    }

    @Test
    void productChanged_shouldApplyOnce_whenSameEventDeliveredTwice() {
        var body = publishEvent(newProduct.envelope());
        var stored = awaitProductVersion(newProduct.productVersion());
        awaitConsumed();

        bus.publish(PRODUCT_CHANGED, body);

        awaitConsumed();
        assertThat(productRepository.find(newProduct.productId())).contains(stored);
        assertThat(tables.items(DynamoDbTables.PRODUCTS)).hasSize(1);
        verify(placementAdvisor).advise(any());
    }

    @Test
    void productChanged_shouldNotListProduct_whenDefaultPriceMissing() {
        publishEvent(newProduct.withoutDefaultPrice().envelope());

        var stored = awaitProductVersion(newProduct.productVersion());

        assertThat(stored.browseName()).isEmpty();
        assertThat(productRepository.findByFolder(LEAF_FOLDER_ID, PAGE_LIMIT, Optional.empty()).items()).isEmpty();
    }

    @Test
    void productChanged_shouldSaveNothing_whenAiFails() {
        when(placementAdvisor.advise(any())).thenThrow(new IllegalStateException("Model unavailable"));

        publishEvent(newProduct.envelope());

        var deadLetters = awaitDeadLettered();

        assertThat(deadLetters).hasSize(1);
        verify(placementAdvisor, atLeast(2)).advise(any());
        assertThat(tables.items(DynamoDbTables.PRODUCTS)).isEmpty();
        assertThat(tables.items(DynamoDbTables.FOLDERS)).isEmpty();
    }

    @Test
    void productChanged_shouldEvictCachedFolderPages_whenProductStored() {
        publishEvent(newProduct.envelope());
        awaitProductVersion(newProduct.productVersion());
        productPageCache.put(LEAF_FOLDER_ID, PAGE_LIMIT, Optional.empty(), new CachedPage(List.of(), Optional.empty()));

        publishEvent(newProduct.withVersion(2).envelope());

        await().atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> productPageCache.lookup(LEAF_FOLDER_ID, PAGE_LIMIT,
                        Optional.empty()) instanceof PageLookup.Miss);
        assertThat(productRepository.find(newProduct.productId())).map(ProductItem::getVersion).contains(2L);
    }

    @Test
    void productChanged_shouldNotCallAdvisor_whenProductKnownAndVersionEqual() {
        publishEvent(newProduct.envelope());
        var stored = awaitProductVersion(newProduct.productVersion());
        awaitConsumed();

        publishEvent(newProduct.withDefaultPrice("1.00").envelope());

        awaitConsumed();
        assertThat(productRepository.find(newProduct.productId())).contains(stored);
        verify(placementAdvisor).advise(any());
    }

    private ProductItem awaitProductVersion(long version) {
        return await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> productRepository.find(newProduct.productId()),
                        product -> product.map(ProductItem::getVersion).filter(stored -> stored == version).isPresent())
                .orElseThrow();
    }
}
