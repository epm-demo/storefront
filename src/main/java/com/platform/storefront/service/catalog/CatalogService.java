package com.platform.storefront.service.catalog;

import com.platform.storefront.cache.CachedFolder;
import com.platform.storefront.cache.CachedPage;
import com.platform.storefront.cache.FolderTreeCache;
import com.platform.storefront.cache.MissingFolderCache;
import com.platform.storefront.cache.PageLoadCoalescer;
import com.platform.storefront.cache.PageLookup;
import com.platform.storefront.cache.ProductPageCache;
import com.platform.storefront.dto.FolderTreeDto;
import com.platform.storefront.dto.ProductDto;
import com.platform.storefront.dto.ProductPageDto;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.client.CallerResolver;
import com.platform.storefront.service.exceptions.ResourceNotFoundException;
import com.platform.storefront.service.folder.FolderService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CatalogService {

    private final FolderService folderService;
    private final FolderTreeCache folderTreeCache;
    private final MissingFolderCache missingFolderCache;
    private final ProductPageCache productPageCache;
    private final PageLoadCoalescer pageLoadCoalescer;
    private final ProductRepository productRepository;
    private final CallerResolver callerResolver;
    private final CatalogMapper catalogMapper;

    public FolderTreeDto folderTree() {
        requireKnownCaller();
        return catalogMapper.toTreeDto(loadTree());
    }

    public ProductPageDto folderProducts(UUID folderId, int limit, Optional<String> cursor) {
        var client = callerResolver.currentClient();
        requireFolder(folderId);
        return firstPageWithItems(folderId.toString(), limit, cursor, client.getPriceTypeId());
    }

    public ProductDto product(UUID productId) {
        var client = callerResolver.currentClient();
        return productRepository
                .find(productId.toString())
                .map(catalogMapper::toCached)
                .flatMap(product -> catalogMapper.toDto(product, client.getPriceTypeId()))
                .orElseThrow(() -> new ResourceNotFoundException("Product", productId.toString()));
    }

    private void requireKnownCaller() {
        callerResolver.currentClient();
    }

    private void requireFolder(UUID folderId) {
        if (!FolderTrees.contains(loadTree(), folderId) && !isStored(folderId)) {
            throw new ResourceNotFoundException("Folder", folderId.toString());
        }
    }

    private boolean isStored(UUID folderId) {
        return !missingFolderCache.isMissing(folderId, this::isStoredWithTreeRefresh);
    }

    private boolean isStoredWithTreeRefresh(UUID folderId) {
        var stored = folderService.exists(folderId.toString());
        if (stored) {
            folderTreeCache.invalidate();
        }
        return stored;
    }

    private List<CachedFolder> loadTree() {
        return folderTreeCache.getOrLoad(() -> FolderTrees.assemble(folderService.readTree()));
    }

    private ProductPageDto firstPageWithItems(String folderId, int limit, Optional<String> cursor,
            String priceTypeId) {
        var page = catalogMapper.toPageDto(storedPage(folderId, limit, cursor), priceTypeId);
        while (page.getItems().isEmpty() && page.getNextCursor() != null) {
            page = catalogMapper.toPageDto(storedPage(folderId, limit, Optional.of(page.getNextCursor())), priceTypeId);
        }
        return page;
    }

    private CachedPage storedPage(String folderId, int limit, Optional<String> cursor) {
        return switch (productPageCache.lookup(folderId, limit, cursor)) {
            case PageLookup.Hit hit -> hit.page();
            case PageLookup.Miss miss -> coalescedLoad(folderId, limit, cursor, true);
            case PageLookup.Unavailable unavailable -> coalescedLoad(folderId, limit, cursor, false);
        };
    }

    private CachedPage coalescedLoad(String folderId, int limit, Optional<String> cursor, boolean recheckCache) {
        return pageLoadCoalescer.load(
                ProductPageCache.pageKey(folderId, limit, cursor),
                () -> recheckCache
                        ? recheckedLoad(folderId, limit, cursor)
                        : loadAndCachePage(folderId, limit, cursor));
    }

    private CachedPage recheckedLoad(String folderId, int limit, Optional<String> cursor) {
        return switch (productPageCache.lookup(folderId, limit, cursor)) {
            case PageLookup.Hit hit -> hit.page();
            case PageLookup.Miss miss -> loadAndCachePage(folderId, limit, cursor);
            case PageLookup.Unavailable unavailable -> loadAndCachePage(folderId, limit, cursor);
        };
    }

    private CachedPage loadAndCachePage(String folderId, int limit, Optional<String> cursor) {
        var folderPage = productRepository.findByFolder(folderId, limit, cursor);
        var page = new CachedPage(
                folderPage.items().stream().map(catalogMapper::toCached).toList(), folderPage.nextCursor());
        productPageCache.put(folderId, limit, cursor, page);
        return page;
    }
}
