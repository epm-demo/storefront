package com.platform.storefront.service.catalog;

import static com.platform.storefront.fixture.ItemFixtures.client;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.cache.CachedFolder;
import com.platform.storefront.cache.CachedPage;
import com.platform.storefront.cache.CachedProduct;
import com.platform.storefront.cache.FolderTreeCache;
import com.platform.storefront.cache.ProductPageCache;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.dto.FolderTreeDto;
import com.platform.storefront.dto.ProductDto;
import com.platform.storefront.dto.ProductPageDto;
import com.platform.storefront.repositories.FolderPage;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.client.CallerResolver;
import com.platform.storefront.service.exceptions.ResourceNotFoundException;
import com.platform.storefront.service.exceptions.UnknownCallerException;
import com.platform.storefront.service.folder.FolderService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CatalogServiceTest {

    private static final UUID FOLDER_ID = UUID.fromString("c2a8e6d4-3f1b-4a5c-9d7e-8b0f2a4c6e81");
    private static final UUID PRODUCT_ID = UUID.fromString("5d3c9a1e-7b2f-4e60-8a4d-2f1b6c9e0a73");
    private static final String PRICE_TYPE = "wholesale";
    private static final int LIMIT = 20;

    @Mock
    private FolderService folderService;

    @Mock
    private FolderTreeCache folderTreeCache;

    @Mock
    private ProductPageCache productPageCache;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CallerResolver callerResolver;

    @Mock
    private CatalogMapper catalogMapper;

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

        assertThatThrownBy(() -> catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void folderProducts_shouldReturnCachedPage_whenPageCached() {
        givenClient();
        givenTree(new CachedFolder(FOLDER_ID, "Oils", List.of()));
        var cached = new CachedPage(List.of(), Optional.empty());
        var dto = new ProductPageDto();
        when(productPageCache.get(FOLDER_ID.toString(), LIMIT, Optional.empty())).thenReturn(Optional.of(cached));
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
        when(productPageCache.get(FOLDER_ID.toString(), LIMIT, cursor)).thenReturn(Optional.empty());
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
        when(productPageCache.get(FOLDER_ID.toString(), LIMIT, Optional.of("second"))).thenReturn(Optional.empty());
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
        verify(productPageCache, never()).get(FOLDER_ID.toString(), LIMIT, Optional.of("second"));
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

        assertThatThrownBy(() -> catalogService.folderProducts(FOLDER_ID, LIMIT, Optional.empty()))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(folderService).readTree();
    }

    private void givenClient() {
        when(callerResolver.currentClient()).thenReturn(client(UUID.randomUUID().toString(), PRICE_TYPE));
    }

    private void givenTree(CachedFolder... folders) {
        when(folderTreeCache.getOrLoad(any())).thenReturn(List.of(folders));
    }

    private CachedPage givenCachedPage(Optional<String> cursor, Optional<String> nextCursor) {
        var product = new CachedProduct(UUID.randomUUID(), "Oil", "d", FOLDER_ID, List.of());
        var page = new CachedPage(List.of(product), nextCursor);
        when(productPageCache.get(FOLDER_ID.toString(), LIMIT, cursor)).thenReturn(Optional.of(page));
        return page;
    }

    private static ProductPageDto pageDto(List<ProductDto> items, Optional<String> nextCursor) {
        var dto = new ProductPageDto(items);
        nextCursor.ifPresent(dto::setNextCursor);
        return dto;
    }
}
