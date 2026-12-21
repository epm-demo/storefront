package com.platform.storefront.service.catalog;

import static com.platform.storefront.fixture.ItemFixtures.browsableProduct;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.storefront.cache.FolderTreeCache;
import com.platform.storefront.cache.MissingFolderCache;
import com.platform.storefront.cache.ProductPageCache;
import com.platform.storefront.config.CacheProperties;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.folder.FolderChain;
import com.platform.storefront.service.folder.FolderService;
import com.platform.storefront.service.payload.ProductChangedPayload;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class ProductCatalogServiceTest {

    private static final UUID PRODUCT_ID = UUID.fromString("5d3c9a1e-7b2f-4e60-8a4d-2f1b6c9e0a73");
    private static final UUID BASE_UNIT_ID = UUID.fromString("a1d46b3e-2c7f-4e91-8b05-6f3a9d2c7e12");
    private static final UUID DEFAULT_PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");
    private static final UUID WHOLESALE_PRICE_TYPE_ID = UUID.fromString("2c6d8f14-9a3e-4b70-85d1-f4e7a0b3c629");
    private static final String SUPPLIER_NAME = "SUNFLOWER OIL 1L PET";
    private static final String CATEGORY_NAME = "Cooking oils";
    private static final String GROCERY_ID = "0b7e4f2a-1c3d-4e5f-8a9b-6c7d8e9f0a1b";
    private static final String OILS_ID = "c2a8e6d4-3f1b-4a5c-9d7e-8b0f2a4c6e81";
    private static final String NEW_FOLDER_ID = "f4e2c0a8-6b4d-4f2e-8c0a-2e4f6a8c0e2b";
    private static final String STOREFRONT_NAME = "Sunflower oil, 1 l";
    private static final String DESCRIPTION = "Refined sunflower oil in a 1 litre bottle.";
    private static final String KEPT_NAME = "Sunflower oil, classic, 1 l";
    private static final String KEPT_DESCRIPTION = "Edited storefront description.";
    private static final long STORED_VERSION = 3;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private FolderService folderService;

    @Mock
    private ProductPlacementAdvisor placementAdvisor;

    @Mock
    private ProductPageCache productPageCache;

    @Mock
    private FolderTreeCache folderTreeCache;

    @Mock
    private MissingFolderCache missingFolderCache;

    @InjectMocks
    private ProductCatalogService service;

    @Test
    void apply_shouldCallAdvisorOnce_whenProductIsNew() {
        givenNewProductPlacedIn(existingFolderPlacement());

        service.apply(change(1, true));

        verify(placementAdvisor).advise(any());
    }

    @Test
    void apply_shouldAskAdvisorWithSupplierNamesAndFolderPaths_whenProductIsNew() {
        givenNewProductPlacedIn(existingFolderPlacement());
        when(folderService.readTree())
                .thenReturn(List.of(new FolderItem(OILS_ID, "Oils", GROCERY_ID),
                        new FolderItem(GROCERY_ID, "Grocery", "root")));

        service.apply(change(1, true));

        var request = ArgumentCaptor.forClass(PlacementRequest.class);
        verify(placementAdvisor).advise(request.capture());
        assertThat(request.getValue()).isEqualTo(new PlacementRequest(SUPPLIER_NAME, CATEGORY_NAME,
                List.of(new FolderPath(GROCERY_ID, "Grocery"), new FolderPath(OILS_ID, "Grocery > Oils"))));
    }

    @Test
    void apply_shouldStoreAdvisedNameDescriptionAndFolder_whenProductIsNew() {
        givenNewProductPlacedIn(existingFolderPlacement());

        service.apply(change(1, true));

        assertThat(createdProduct())
                .extracting(ProductItem::getStorefrontName, ProductItem::getDescription, ProductItem::getFolderId,
                        ProductItem::getBrowseFolderId, ProductItem::getBrowseName)
                .containsExactly(STOREFRONT_NAME, DESCRIPTION, OILS_ID, OILS_ID, "sunflower oil, 1 l");
    }

    @Test
    void apply_shouldStoreSupplierData_whenProductIsNew() {
        givenNewProductPlacedIn(existingFolderPlacement());

        service.apply(change(1, true));

        var created = createdProduct();
        assertThat(created)
                .extracting(ProductItem::getProductId, ProductItem::getOriginalName, ProductItem::getVersion)
                .containsExactly(PRODUCT_ID.toString(), SUPPLIER_NAME, 1L);
        assertThat(created.getUnits()).containsExactly(new UnitItem(BASE_UNIT_ID.toString(), "pcs", "1", true));
        assertThat(created.getPrices()).containsExactly(new PriceItem(DEFAULT_PRICE_TYPE_ID.toString(), "850.00", true),
                new PriceItem(WHOLESALE_PRICE_TYPE_ID.toString(), "800.00", false));
    }

    @Test
    void apply_shouldCreateFolderChain_whenAdvisorProposesNewFolder() {
        var segments = List.of("Oils", "Sunflower");
        givenNewProductPlacedIn(
                new Placement.NewFolderPlacement(STOREFRONT_NAME, DESCRIPTION, GROCERY_ID, segments));
        when(folderService.ensureChain(GROCERY_ID, segments)).thenReturn(new FolderChain(NEW_FOLDER_ID, true));

        service.apply(change(1, true));

        assertThat(createdProduct().getFolderId()).isEqualTo(NEW_FOLDER_ID);
    }

    @Test
    void apply_shouldInvalidateFolderTree_whenFolderChainCreated() {
        var segments = List.of("Oils");
        givenNewProductPlacedIn(new Placement.NewFolderPlacement(STOREFRONT_NAME, DESCRIPTION, GROCERY_ID, segments));
        when(folderService.ensureChain(GROCERY_ID, segments)).thenReturn(new FolderChain(NEW_FOLDER_ID, true));

        service.apply(change(1, true));

        verify(folderTreeCache).invalidate();
    }

    @Test
    void apply_shouldKeepFolderTree_whenFolderChainAlreadyExisted() {
        var segments = List.of("Oils");
        givenNewProductPlacedIn(new Placement.NewFolderPlacement(STOREFRONT_NAME, DESCRIPTION, GROCERY_ID, segments));
        when(folderService.ensureChain(GROCERY_ID, segments)).thenReturn(new FolderChain(NEW_FOLDER_ID, false));

        service.apply(change(1, true));

        verifyNoInteractions(folderTreeCache);
    }

    @Test
    void apply_shouldClearMissingFolderCache_whenFolderChainCreated() {
        var segments = List.of("Oils");
        givenNewProductPlacedIn(new Placement.NewFolderPlacement(STOREFRONT_NAME, DESCRIPTION, GROCERY_ID, segments));
        when(folderService.ensureChain(GROCERY_ID, segments)).thenReturn(new FolderChain(NEW_FOLDER_ID, true));

        service.apply(change(1, true));

        verify(missingFolderCache).invalidate();
    }

    @Test
    void apply_shouldKeepMissingFolderCache_whenFolderChainAlreadyExisted() {
        var segments = List.of("Oils");
        givenNewProductPlacedIn(new Placement.NewFolderPlacement(STOREFRONT_NAME, DESCRIPTION, GROCERY_ID, segments));
        when(folderService.ensureChain(GROCERY_ID, segments)).thenReturn(new FolderChain(NEW_FOLDER_ID, false));

        service.apply(change(1, true));

        verifyNoInteractions(missingFolderCache);
    }

    @Test
    void apply_shouldRefreshInsteadOfCreatingFolders_whenProductAppearsBeforeFolderCreation() {
        var segments = List.of("Oils");
        when(productRepository.find(PRODUCT_ID.toString()))
                .thenReturn(Optional.empty(), Optional.of(storedProduct(STORED_VERSION)));
        when(placementAdvisor.advise(any()))
                .thenReturn(new Placement.NewFolderPlacement(STOREFRONT_NAME, DESCRIPTION, GROCERY_ID, segments));
        when(productRepository.replaceIfVersion(any(), anyLong())).thenReturn(true);

        service.apply(change(STORED_VERSION + 1, true));

        verify(folderService, never()).ensureChain(anyString(), any());
        verify(productRepository, never()).createIfAbsent(any());
        verifyNoInteractions(folderTreeCache);
        assertThat(replacedProduct().getVersion()).isEqualTo(STORED_VERSION + 1);
    }

    @Test
    void apply_shouldNotCreateFolders_whenAdvisorPicksExistingFolder() {
        givenNewProductPlacedIn(existingFolderPlacement());

        service.apply(change(1, true));

        verify(folderService, never()).ensureChain(anyString(), any());
    }

    @Test
    void apply_shouldStoreWithoutBrowseName_whenDefaultPriceMissing() {
        givenNewProductPlacedIn(existingFolderPlacement());

        service.apply(change(1, false));

        assertThat(createdProduct().browseName()).isEmpty();
    }

    @Test
    void apply_shouldEvictFolderPages_whenProductCreated() {
        givenNewProductPlacedIn(existingFolderPlacement());

        service.apply(change(1, true));

        verify(productPageCache).evictFolder(OILS_ID);
    }

    @Test
    void apply_shouldPropagateFailure_whenAdvisorFails() {
        when(productRepository.find(PRODUCT_ID.toString())).thenReturn(Optional.empty());
        var failure = new AdvisorUnavailableException();
        when(placementAdvisor.advise(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.apply(change(1, true))).isSameAs(failure);
    }

    @Test
    void apply_shouldStoreNothing_whenAdvisorFails() {
        when(productRepository.find(PRODUCT_ID.toString())).thenReturn(Optional.empty());
        when(placementAdvisor.advise(any())).thenThrow(new AdvisorUnavailableException());

        assertThatThrownBy(() -> service.apply(change(1, true))).isInstanceOf(AdvisorUnavailableException.class);

        verify(productRepository, never()).createIfAbsent(any());
        verify(folderService, never()).ensureChain(anyString(), any());
        verifyNoInteractions(productPageCache);
    }

    @Test
    void apply_shouldNotCallAdvisor_whenProductKnown() {
        givenStoredProduct();
        when(productRepository.replaceIfVersion(any(), anyLong())).thenReturn(true);

        service.apply(change(STORED_VERSION + 1, true));

        verifyNoInteractions(placementAdvisor);
    }

    @Test
    void apply_shouldKeepStorefrontNameDescriptionAndFolder_whenProductKnownAndVersionNewer() {
        givenStoredProduct();
        when(productRepository.replaceIfVersion(any(), anyLong())).thenReturn(true);

        service.apply(change(STORED_VERSION + 1, true));

        assertThat(replacedProduct())
                .extracting(ProductItem::getStorefrontName, ProductItem::getDescription, ProductItem::getFolderId,
                        ProductItem::getBrowseName)
                .containsExactly(KEPT_NAME, KEPT_DESCRIPTION, OILS_ID, KEPT_NAME.toLowerCase(Locale.ROOT));
    }

    @Test
    void apply_shouldRefreshSupplierData_whenProductKnownAndVersionNewer() {
        givenStoredProduct();
        when(productRepository.replaceIfVersion(any(), anyLong())).thenReturn(true);

        service.apply(change(STORED_VERSION + 1, true));

        var replaced = replacedProduct();
        assertThat(replaced)
                .extracting(ProductItem::getOriginalName, ProductItem::getVersion)
                .containsExactly(SUPPLIER_NAME, STORED_VERSION + 1);
        assertThat(replaced.getPrices()).extracting(PriceItem::getPrice).containsExactly("850.00", "800.00");
        assertThat(replaced.getUnits()).extracting(UnitItem::getName).containsExactly("pcs");
    }

    @Test
    void apply_shouldReplaceOnlyStoredVersion_whenProductKnownAndVersionNewer() {
        givenStoredProduct();
        when(productRepository.replaceIfVersion(any(), anyLong())).thenReturn(true);

        service.apply(change(STORED_VERSION + 1, true));

        verify(productRepository).replaceIfVersion(any(), eq(STORED_VERSION));
    }

    @Test
    void apply_shouldDropBrowseName_whenKnownProductLosesDefaultPrice() {
        givenStoredProduct();
        when(productRepository.replaceIfVersion(any(), anyLong())).thenReturn(true);

        service.apply(change(STORED_VERSION + 1, false));

        assertThat(replacedProduct().browseName()).isEmpty();
    }

    @Test
    void apply_shouldEvictFolderPages_whenProductUpdated() {
        givenStoredProduct();
        when(productRepository.replaceIfVersion(any(), anyLong())).thenReturn(true);

        service.apply(change(STORED_VERSION + 1, true));

        verify(productPageCache).evictFolder(OILS_ID);
    }

    @ParameterizedTest
    @ValueSource(longs = {STORED_VERSION - 1, STORED_VERSION})
    void apply_shouldIgnoreChange_whenVersionNotNewer(long receivedVersion) {
        givenStoredProduct();

        service.apply(change(receivedVersion, true));

        verify(productRepository, never()).replaceIfVersion(any(), anyLong());
        verify(productRepository, never()).createIfAbsent(any());
        verifyNoInteractions(placementAdvisor);
        verify(productPageCache).evictFolder(OILS_ID);
    }

    @Test
    void apply_shouldThrowConcurrentUpdate_whenStoredVersionChangedDuringUpdate() {
        givenStoredProduct();
        when(productRepository.replaceIfVersion(any(), anyLong())).thenReturn(false);

        assertThatThrownBy(() -> service.apply(change(STORED_VERSION + 1, true)))
                .isInstanceOf(ConcurrentProductUpdateException.class)
                .hasMessageContaining(PRODUCT_ID.toString());
        verifyNoInteractions(productPageCache);
    }

    @Test
    void apply_shouldApplyAsUpdate_whenCreationRaceLost() {
        when(productRepository.find(PRODUCT_ID.toString()))
                .thenReturn(Optional.empty(), Optional.of(storedProduct(1)));
        when(placementAdvisor.advise(any())).thenReturn(existingFolderPlacement());
        when(productRepository.createIfAbsent(any())).thenReturn(false);
        when(productRepository.replaceIfVersion(any(), anyLong())).thenReturn(true);

        service.apply(change(2, true));

        assertThat(replacedProduct())
                .extracting(ProductItem::getStorefrontName, ProductItem::getVersion)
                .containsExactly(KEPT_NAME, 2L);
    }

    @Test
    void apply_shouldIgnoreChange_whenCreationRaceLostToSameVersion() {
        when(productRepository.find(PRODUCT_ID.toString()))
                .thenReturn(Optional.empty(), Optional.of(storedProduct(1)));
        when(placementAdvisor.advise(any())).thenReturn(existingFolderPlacement());
        when(productRepository.createIfAbsent(any())).thenReturn(false);

        service.apply(change(1, true));

        verify(productRepository, never()).replaceIfVersion(any(), anyLong());
        verify(productPageCache).evictFolder(OILS_ID);
    }

    @Test
    void apply_shouldThrowConcurrentUpdate_whenCreationRaceLostAndProductUnreadable() {
        when(productRepository.find(PRODUCT_ID.toString())).thenReturn(Optional.empty());
        when(placementAdvisor.advise(any())).thenReturn(existingFolderPlacement());
        when(productRepository.createIfAbsent(any())).thenReturn(false);

        assertThatThrownBy(() -> service.apply(change(1, true)))
                .isInstanceOf(ConcurrentProductUpdateException.class)
                .hasMessage("Product %s was reported as created concurrently but cannot be read", PRODUCT_ID);
    }

    @Test
    void apply_shouldStoreProduct_whenCacheEvictionFails() {
        var redis = mock(StringRedisTemplate.class);
        when(redis.delete(anyString())).thenThrow(new RedisConnectionFailureException("down"));
        var cache = new ProductPageCache(redis, JsonMapper.builder().build(),
                new CacheProperties(Duration.ofMinutes(1), Duration.ofMinutes(1), Duration.ofMinutes(5), 0.0,
                        Duration.ofSeconds(5), 10_000),
                RandomGenerator.getDefault());
        var serviceWithFailingCache = new ProductCatalogService(productRepository, folderService, placementAdvisor,
                cache, folderTreeCache, missingFolderCache);
        givenNewProductPlacedIn(existingFolderPlacement());

        serviceWithFailingCache.apply(change(1, true));

        assertThat(createdProduct().getProductId()).isEqualTo(PRODUCT_ID.toString());
        verify(redis).delete("storefront:folder-pages:" + OILS_ID);
    }

    private void givenNewProductPlacedIn(Placement placement) {
        when(productRepository.find(PRODUCT_ID.toString())).thenReturn(Optional.empty());
        when(placementAdvisor.advise(any())).thenReturn(placement);
        when(productRepository.createIfAbsent(any())).thenReturn(true);
    }

    private void givenStoredProduct() {
        when(productRepository.find(PRODUCT_ID.toString())).thenReturn(Optional.of(storedProduct(STORED_VERSION)));
    }

    private ProductItem createdProduct() {
        var captor = ArgumentCaptor.forClass(ProductItem.class);
        verify(productRepository).createIfAbsent(captor.capture());
        return captor.getValue();
    }

    private ProductItem replacedProduct() {
        var captor = ArgumentCaptor.forClass(ProductItem.class);
        verify(productRepository).replaceIfVersion(captor.capture(), anyLong());
        return captor.getValue();
    }

    private static Placement existingFolderPlacement() {
        return new Placement.ExistingFolderPlacement(STOREFRONT_NAME, DESCRIPTION, OILS_ID);
    }

    private static ProductItem storedProduct(long version) {
        return browsableProduct(PRODUCT_ID, KEPT_NAME, KEPT_DESCRIPTION, OILS_ID, version).toBuilder()
                .originalName("SUNFLOWER OIL 1L")
                .units(List.of(new UnitItem(BASE_UNIT_ID.toString(), "piece", "1", true)))
                .prices(List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID.toString(), "790.00", true)))
                .build();
    }

    private static ProductChangedPayload change(long version, boolean hasDefaultPrice) {
        return new ProductChangedPayload(PRODUCT_ID, "SKU-1001",
                UUID.fromString("e4a07c19-3b5d-4f82-9c16-1d8b6a2f5e73"),
                CATEGORY_NAME, SUPPLIER_NAME, version,
                List.of(new ProductChangedPayload.Unit(BASE_UNIT_ID, "pcs", "1", true)),
                List.of(new ProductChangedPayload.Price(DEFAULT_PRICE_TYPE_ID, "850.00", hasDefaultPrice),
                        new ProductChangedPayload.Price(WHOLESALE_PRICE_TYPE_ID, "800.00", false)));
    }

    private static final class AdvisorUnavailableException extends RuntimeException {

        private AdvisorUnavailableException() {
            super("Placement model unavailable");
        }
    }
}
