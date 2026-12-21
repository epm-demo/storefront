package com.platform.storefront.service.catalog;

import static com.platform.storefront.fixture.ItemFixtures.client;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.github.benmanes.caffeine.cache.Ticker;
import com.platform.storefront.cache.CachedFolder;
import com.platform.storefront.cache.CachedPage;
import com.platform.storefront.cache.CachedProduct;
import com.platform.storefront.cache.FolderTreeCache;
import com.platform.storefront.cache.MissingFolderCache;
import com.platform.storefront.cache.PageLoadCoalescer;
import com.platform.storefront.cache.PageLookup;
import com.platform.storefront.cache.ProductPageCache;
import com.platform.storefront.config.CacheProperties;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.dto.FolderTreeDto;
import com.platform.storefront.dto.ProductDto;
import com.platform.storefront.dto.ProductPageDto;
import com.platform.storefront.fixture.ConcurrentCallers;
import com.platform.storefront.repositories.FolderPage;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.client.CallerResolver;
import com.platform.storefront.service.exceptions.ResourceNotFoundException;
import com.platform.storefront.service.exceptions.UnknownCallerException;
import com.platform.storefront.service.folder.FolderService;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.exception.SdkClientException;

@ExtendWith(MockitoExtension.class)
class CatalogServiceTest {

    private static final UUID FOLDER_ID = UUID.fromString("c2a8e6d4-3f1b-4a5c-9d7e-8b0f2a4c6e81");
    private static final UUID PRODUCT_ID = UUID.fromString("5d3c9a1e-7b2f-4e60-8a4d-2f1b6c9e0a73");
    private static final String PRICE_TYPE = "wholesale";
    private static final int LIMIT = 20;
    private static final int CONCURRENT_CALLERS = 20;

    @Mock
    private FolderService folderService;

    @Mock
    private FolderTreeCache folderTreeCache;

    @Mock
    private MissingFolderCache missingFolderCache;

    @Mock
    private ProductPageCache productPageCache;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CallerResolver callerResolver;

    @Mock
    private CatalogMapper catalogMapper;

    @Spy
    private PageLoadCoalescer pageLoadCoalescer = new PageLoadCoalescer();

    @InjectMocks
    private CatalogService catalogService;

    @Test
    void folderTree_shouldMapCachedTree_whenCallerKnown() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        var dto = new FolderTreeDto();
        when(catalogMapper.toTreeDto(any())).thenReturn(dto);

        var result = catalogService.folderTree();

        assertThat(result).isSameAs(dto);
    }

    @Test
    void folderTree_shouldThrowUnknownCaller_whenCallerNotRegistered() {
        when(callerResolver.currentClient()).thenThrow(new UnknownCallerException());

        assertThatThrownBy(() -> catalogService.folderTree()).isInstanceOf(UnknownCallerException.class);
        verify(catalogMapper, never()).toTreeDto(any());
    }

    @Test
    void folderProducts_shouldThrowNotFound_whenFolderNotInTree() {
        givenClient();
        givenTree(new CachedFolder(UUID.randomUUID(), "Other", List.of()));
        givenMissingInStore();

        assertThatThrownBy(() -> catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void folderProducts_shouldNotAskStore_whenFolderInTree() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        givenEmptyCachedPage();

        catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty());

        verify(folderService, never()).exists(any());
        verifyNoInteractions(missingFolderCache);
    }

    @Test
    void folderProducts_shouldServePage_whenFolderOnlyInStore() {
        givenClient();
        givenTree(new CachedFolder(UUID.randomUUID(), "Other", List.of()));
        when(folderService.exists(FOLDER_ID.toString())).thenReturn(true);
        var dto = givenEmptyCachedPage();

        var result = serviceWithRealMissingFolderCache().folderProducts(FOLDER_ID, LIMIT, Optional.empty());

        assertThat(result).isSameAs(dto);
    }

    @Test
    void folderProducts_shouldEvictFolderTree_whenFolderOnlyInStore() {
        givenClient();
        givenTree(new CachedFolder(UUID.randomUUID(), "Other", List.of()));
        when(folderService.exists(FOLDER_ID.toString())).thenReturn(true);
        givenEmptyCachedPage();

        serviceWithRealMissingFolderCache().folderProducts(FOLDER_ID, LIMIT, Optional.empty());

        verify(folderTreeCache).invalidate();
    }

    @Test
    void folderProducts_shouldThrowFolderNotFoundAndKeepTree_whenFolderNotInStore() {
        givenClient();
        givenTree(new CachedFolder(UUID.randomUUID(), "Other", List.of()));
        when(folderService.exists(FOLDER_ID.toString())).thenReturn(false);
        var service = serviceWithRealMissingFolderCache();

        assertThatThrownBy(() -> service.folderProducts(FOLDER_ID, LIMIT, Optional.empty()))
                .isInstanceOfSatisfying(ResourceNotFoundException.class, e -> assertThat(e.arguments())
                        .containsExactly("Folder", FOLDER_ID.toString()));
        verify(folderTreeCache, never()).invalidate();
    }

    @Test
    void folderProducts_shouldThrowNotFoundWithoutStoreRead_whenMissCached() {
        givenClient();
        givenTree(new CachedFolder(UUID.randomUUID(), "Other", List.of()));
        when(folderService.exists(FOLDER_ID.toString())).thenReturn(false);
        var service = serviceWithRealMissingFolderCache();
        assertThatThrownBy(() -> service.folderProducts(FOLDER_ID, LIMIT, Optional.empty()))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> service.folderProducts(FOLDER_ID, LIMIT, Optional.empty()))
                .isInstanceOfSatisfying(ResourceNotFoundException.class, e -> assertThat(e.arguments())
                        .containsExactly("Folder", FOLDER_ID.toString()));
        verify(folderService, times(1)).exists(FOLDER_ID.toString());
    }

    @Test
    void folderProducts_shouldReturnCachedPage_whenPageCached() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        var cached = new CachedPage(List.of(), Optional.empty());
        var dto = new ProductPageDto();
        when(productPageCache.lookup(FOLDER_ID.toString(), LIMIT, Optional.empty()))
                .thenReturn(new PageLookup.Hit(cached));
        when(catalogMapper.toPageDto(cached, PRICE_TYPE)).thenReturn(dto);

        var result = catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty());

        assertThat(result).isSameAs(dto);
        verify(productRepository, never()).findByFolder(any(), anyInt(), any());
    }

    @Test
    void folderProducts_shouldLoadAndCachePage_whenPageNotCached() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        var cursor = Optional.of("cur");
        var item = new ProductItem();
        var cachedProduct = new CachedProduct(PRODUCT_ID, "Oil", "d", FOLDER_ID, List.of());
        var dto = new ProductPageDto();
        when(productPageCache.lookup(FOLDER_ID.toString(), LIMIT, cursor)).thenReturn(new PageLookup.Miss());
        when(productRepository.findByFolder(FOLDER_ID.toString(), LIMIT, cursor))
                .thenReturn(new FolderPage(List.of(item), Optional.of("next")));
        when(catalogMapper.toCached(item)).thenReturn(cachedProduct);
        var expectedPage = new CachedPage(List.of(cachedProduct), Optional.of("next"));
        when(catalogMapper.toPageDto(expectedPage, PRICE_TYPE)).thenReturn(dto);

        var result = catalogService.folderProducts(FOLDER_ID, LIMIT, cursor);

        assertThat(result).isSameAs(dto);
        verify(productPageCache).put(FOLDER_ID.toString(), LIMIT, cursor, expectedPage);
    }

    @Test
    void folderProducts_shouldReadNextStoredPage_whenFirstPageFiltersToNothingForCaller() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        var filteredOut = givenCachedPage(Optional.empty(), Optional.of("second"));
        when(catalogMapper.toPageDto(filteredOut, PRICE_TYPE)).thenReturn(pageDto(List.of(), Optional.of("second")));
        var item = new ProductItem();
        var cachedProduct = new CachedProduct(PRODUCT_ID, "Oil", "d", FOLDER_ID, List.of());
        when(productPageCache.lookup(FOLDER_ID.toString(), LIMIT, Optional.of("second")))
                .thenReturn(new PageLookup.Miss());
        when(productRepository.findByFolder(FOLDER_ID.toString(), LIMIT, Optional.of("second")))
                .thenReturn(new FolderPage(List.of(item), Optional.empty()));
        when(catalogMapper.toCached(item)).thenReturn(cachedProduct);
        var secondPage = new CachedPage(List.of(cachedProduct), Optional.empty());
        var withItems = pageDto(List.of(new ProductDto()), Optional.empty());
        when(catalogMapper.toPageDto(secondPage, PRICE_TYPE)).thenReturn(withItems);

        var result = catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty());

        assertThat(result).isSameAs(withItems);
        verify(productPageCache).put(FOLDER_ID.toString(), LIMIT, Optional.of("second"), secondPage);
    }

    @Test
    void folderProducts_shouldReturnEmptyLastPage_whenEveryStoredPageFiltersToNothing() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        var first = givenCachedPage(Optional.empty(), Optional.of("second"));
        var last = givenCachedPage(Optional.of("second"), Optional.empty());
        when(catalogMapper.toPageDto(first, PRICE_TYPE)).thenReturn(pageDto(List.of(), Optional.of("second")));
        var emptyLast = pageDto(List.of(), Optional.empty());
        when(catalogMapper.toPageDto(last, PRICE_TYPE)).thenReturn(emptyLast);

        var result = catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty());

        assertThat(result).isSameAs(emptyLast);
        verify(productRepository, never()).findByFolder(any(), anyInt(), any());
    }

    @Test
    void folderProducts_shouldStopAtFirstPage_whenItHasItemsAndCursor() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        var first = givenCachedPage(Optional.empty(), Optional.of("second"));
        var withItems = pageDto(List.of(new ProductDto()), Optional.of("second"));
        when(catalogMapper.toPageDto(first, PRICE_TYPE)).thenReturn(withItems);

        var result = catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty());

        assertThat(result).isSameAs(withItems);
        verify(productPageCache, never()).lookup(FOLDER_ID.toString(), LIMIT, Optional.of("second"));
    }

    @Test
    void product_shouldReturnDtoForClientPriceType_whenProductHasPrice() {
        givenClient();
        var item = new ProductItem();
        var cached = new CachedProduct(PRODUCT_ID, "Oil", "d", FOLDER_ID, List.of());
        var dto = new ProductDto();
        when(productRepository.find(PRODUCT_ID.toString())).thenReturn(Optional.of(item));
        when(catalogMapper.toCached(item)).thenReturn(cached);
        when(catalogMapper.toDto(cached, PRICE_TYPE)).thenReturn(Optional.of(dto));

        assertThat(catalogService.product(PRODUCT_ID)).isSameAs(dto);
    }

    @Test
    void product_shouldThrowNotFound_whenProductMissing() {
        givenClient();
        when(productRepository.find(PRODUCT_ID.toString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> catalogService.product(PRODUCT_ID)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void product_shouldThrowNotFound_whenProductHasNoPriceForCaller() {
        givenClient();
        var item = new ProductItem();
        var cached = new CachedProduct(PRODUCT_ID, "Oil", "d", FOLDER_ID, List.of());
        when(productRepository.find(PRODUCT_ID.toString())).thenReturn(Optional.of(item));
        when(catalogMapper.toCached(item)).thenReturn(cached);
        when(catalogMapper.toDto(cached, PRICE_TYPE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> catalogService.product(PRODUCT_ID)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void folderProducts_shouldAssembleTreeFromFolderService_whenCacheLoads() {
        givenClient();
        when(folderTreeCache.getOrLoad(any())).thenAnswer(invocation -> {
            Supplier<List<CachedFolder>> loader = invocation.getArgument(0);
            return loader.get();
        });
        when(folderService.readTree()).thenReturn(List.of());
        givenMissingInStore();

        assertThatThrownBy(() -> catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty()))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(folderService).readTree();
    }

    @Test
    void folderProducts_shouldReadRepositoryOnce_whenConcurrentMisses() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        when(productPageCache.lookup(FOLDER_ID.toString(), LIMIT, Optional.empty())).thenReturn(new PageLookup.Miss());
        var release = new CountDownLatch(1);
        when(productRepository.findByFolder(FOLDER_ID.toString(), LIMIT, Optional.empty())).thenAnswer(invocation -> {
            release.await();
            return new FolderPage(List.of(), Optional.empty());
        });
        when(catalogMapper.toPageDto(any(), eq(PRICE_TYPE))).thenReturn(new ProductPageDto());
        var callers = ConcurrentCallers.start(CONCURRENT_CALLERS,
                () -> catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty()));
        callers.awaitAllParkedInside(PageLoadCoalescer.class);

        release.countDown();
        callers.awaitOutcomes();

        verify(productRepository, times(1)).findByFolder(FOLDER_ID.toString(), LIMIT, Optional.empty());
    }

    @Test
    void folderProducts_shouldReadRedisOnce_whenRedisUnavailable() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        when(productPageCache.lookup(FOLDER_ID.toString(), LIMIT, Optional.empty()))
                .thenReturn(new PageLookup.Unavailable());
        when(productRepository.findByFolder(FOLDER_ID.toString(), LIMIT, Optional.empty()))
                .thenReturn(new FolderPage(List.of(), Optional.empty()));
        when(catalogMapper.toPageDto(any(), eq(PRICE_TYPE))).thenReturn(new ProductPageDto());

        catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty());

        verify(productPageCache, times(1)).lookup(FOLDER_ID.toString(), LIMIT, Optional.empty());
    }

    @Test
    void folderProducts_shouldReadRepositoryAgain_whenPreviousLoadFailed() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        when(productPageCache.lookup(FOLDER_ID.toString(), LIMIT, Optional.empty())).thenReturn(new PageLookup.Miss());
        when(productRepository.findByFolder(FOLDER_ID.toString(), LIMIT, Optional.empty()))
                .thenThrow(SdkClientException.create("dynamo down"))
                .thenReturn(new FolderPage(List.of(), Optional.empty()));
        var dto = new ProductPageDto();
        when(catalogMapper.toPageDto(any(), eq(PRICE_TYPE))).thenReturn(dto);
        assertThatThrownBy(() -> catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty()))
                .isInstanceOf(SdkClientException.class);

        var result = catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty());

        assertThat(result).isSameAs(dto);
    }

    private void givenClient() {
        when(callerResolver.currentClient()).thenReturn(client(UUID.randomUUID().toString(), PRICE_TYPE));
    }

    private ProductPageDto givenEmptyCachedPage() {
        var cached = new CachedPage(List.of(), Optional.empty());
        var dto = new ProductPageDto();
        when(productPageCache.lookup(FOLDER_ID.toString(), LIMIT, Optional.empty()))
                .thenReturn(new PageLookup.Hit(cached));
        when(catalogMapper.toPageDto(cached, PRICE_TYPE)).thenReturn(dto);
        return dto;
    }

    private CatalogService serviceWithRealMissingFolderCache() {
        var properties = new CacheProperties(Duration.ofMinutes(1), Duration.ofMinutes(1), Duration.ofMinutes(5), 0.0,
                Duration.ofSeconds(5), 10_000);
        return new CatalogService(folderService, folderTreeCache, new MissingFolderCache(properties,
                Ticker.systemTicker()), productPageCache, pageLoadCoalescer, productRepository, callerResolver,
                catalogMapper);
    }

    private void givenMissingInStore() {
        when(missingFolderCache.isMissing(eq(FOLDER_ID), any())).thenReturn(true);
    }

    private void givenTree(CachedFolder... folders) {
        when(folderTreeCache.getOrLoad(any())).thenReturn(List.of(folders));
    }

    private CachedPage givenCachedPage(Optional<String> cursor, Optional<String> nextCursor) {
        var product = new CachedProduct(UUID.randomUUID(), "Oil", "d", FOLDER_ID, List.of());
        var page = new CachedPage(List.of(product), nextCursor);
        when(productPageCache.lookup(FOLDER_ID.toString(), LIMIT, cursor)).thenReturn(new PageLookup.Hit(page));
        return page;
    }

    private static ProductPageDto pageDto(List<ProductDto> items, Optional<String> nextCursor) {
        var dto = new ProductPageDto(items);
        nextCursor.ifPresent(dto::setNextCursor);
        return dto;
    }
}
