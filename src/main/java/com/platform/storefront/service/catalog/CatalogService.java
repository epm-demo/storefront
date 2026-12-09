package com.platform.storefront.service.catalog;

import com.platform.storefront.cache.CachedFolder;
import com.platform.storefront.cache.CachedPage;
import com.platform.storefront.cache.FolderTreeCache;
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
    private final ProductPageCache productPageCache;
    private final ProductRepository productRepository;
    private final CallerResolver callerResolver;
    private final CatalogMapper catalogMapper;

    public FolderTreeDto folderTree() {
        requireKnownCaller();
        return catalogMapper.toTreeDto(loadTree());
    }

    public ProductPageDto folderProducts(UUID folderId, int limit, Optional<String> cursor) {
        var client = callerResolver.currentClient();
        if (!FolderTrees.contains(loadTree(), folderId)) {
            throw new ResourceNotFoundException("Folder", folderId.toString());
        }
        var page = productPageCache
                .get(folderId.toString(), limit, cursor)
                .orElseGet(() -> loadAndCachePage(folderId.toString(), limit, cursor));
        return catalogMapper.toPageDto(page, client.getPriceTypeId());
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

    private List<CachedFolder> loadTree() {
        return folderTreeCache.getOrLoad(() -> FolderTrees.assemble(folderService.readTree()));
    }

    private CachedPage loadAndCachePage(String folderId, int limit, Optional<String> cursor) {
        var folderPage = productRepository.findByFolder(folderId, limit, cursor);
        var page = new CachedPage(
                folderPage.items().stream().map(catalogMapper::toCached).toList(), folderPage.nextCursor());
        productPageCache.put(folderId, limit, cursor, page);
        return page;
    }
}
