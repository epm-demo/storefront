package com.platform.storefront.service.catalog;

import com.platform.storefront.cache.FolderTreeCache;
import com.platform.storefront.cache.MissingFolderCache;
import com.platform.storefront.cache.ProductPageCache;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.folder.FolderService;
import com.platform.storefront.service.payload.ProductChangedPayload;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductCatalogService {

    private final ProductRepository productRepository;
    private final FolderService folderService;
    private final ProductPlacementAdvisor placementAdvisor;
    private final ProductPageCache productPageCache;
    private final FolderTreeCache folderTreeCache;
    private final MissingFolderCache missingFolderCache;

    public void apply(ProductChangedPayload change) {
        productRepository.find(change.productId().toString())
                .ifPresentOrElse(stored -> refresh(stored, change), () -> create(change));
    }

    private void create(ProductChangedPayload change) {
        var placement = placementAdvisor.advise(placementRequest(change));
        var concurrentlyCreated = storedWhenFolderIsNew(placement, change);
        if (concurrentlyCreated.isPresent()) {
            refresh(concurrentlyCreated.get(), change);
            return;
        }
        var product = ProductItems.created(change, placement, placedFolderId(placement));
        if (!productRepository.createIfAbsent(product)) {
            refresh(storedAfterLostRace(product.getProductId()), change);
            return;
        }
        logWritten(LogEvent.PRODUCT_CREATED, product);
        productPageCache.evictFolder(product.getFolderId());
    }

    private void refresh(ProductItem stored, ProductChangedPayload change) {
        if (stored.getVersion() >= change.productVersion()) {
            logIgnored(stored, change);
            productPageCache.evictFolder(stored.getFolderId());
            return;
        }
        var refreshed = ProductItems.refreshed(stored, change);
        if (!productRepository.replaceIfVersion(refreshed, stored.getVersion())) {
            throw new ConcurrentProductUpdateException(stored.getProductId(), stored.getVersion());
        }
        logWritten(LogEvent.PRODUCT_UPDATED, refreshed);
        productPageCache.evictFolder(refreshed.getFolderId());
    }

    private PlacementRequest placementRequest(ProductChangedPayload change) {
        var folders = FolderPaths.of(folderService.readTree());
        return new PlacementRequest(change.name(), change.categoryName(), folders);
    }

    private String placedFolderId(Placement placement) {
        return switch (placement) {
            case Placement.ExistingFolderPlacement existing -> existing.folderId();
            case Placement.NewFolderPlacement proposed -> ensuredFolderId(proposed);
        };
    }

    private String ensuredFolderId(Placement.NewFolderPlacement proposed) {
        var chain = folderService.ensureChain(proposed.parentFolderId(), proposed.segments());
        if (chain.created()) {
            folderTreeCache.invalidate();
            missingFolderCache.invalidate();
        }
        return chain.folderId();
    }

    private Optional<ProductItem> storedWhenFolderIsNew(Placement placement, ProductChangedPayload change) {
        if (placement instanceof Placement.NewFolderPlacement) {
            return productRepository.find(change.productId().toString());
        }
        return Optional.empty();
    }

    private ProductItem storedAfterLostRace(String productId) {
        return productRepository.find(productId).orElseThrow(() -> new ConcurrentProductUpdateException(productId));
    }

    private void logWritten(LogEvent event, ProductItem product) {
        log.atInfo()
                .addKeyValue("event", event)
                .addKeyValue("productId", product.getProductId())
                .addKeyValue("productVersion", product.getVersion())
                .addKeyValue("folderId", product.getFolderId())
                .log("Product stored");
    }

    private void logIgnored(ProductItem stored, ProductChangedPayload change) {
        log.atInfo()
                .addKeyValue("event", LogEvent.PRODUCT_CHANGE_IGNORED)
                .addKeyValue("productId", stored.getProductId())
                .addKeyValue("storedVersion", stored.getVersion())
                .addKeyValue("receivedVersion", change.productVersion())
                .log("Product change is not newer than the stored product");
    }
}
