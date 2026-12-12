package com.platform.storefront.api.controllers;

import com.platform.storefront.api.CatalogApi;
import com.platform.storefront.dto.FolderTreeDto;
import com.platform.storefront.dto.ProductDto;
import com.platform.storefront.dto.ProductPageDto;
import com.platform.storefront.service.catalog.CatalogService;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CatalogController implements CatalogApi {

    private final CatalogService catalogService;

    @Override
    public ResponseEntity<FolderTreeDto> listFolders() {
        return ResponseEntity.ok(catalogService.folderTree());
    }

    @Override
    public ResponseEntity<ProductPageDto> listFolderProducts(UUID folderId, Integer limit, String cursor) {
        return ResponseEntity.ok(catalogService.folderProducts(folderId, limit, Optional.ofNullable(cursor)));
    }

    @Override
    public ResponseEntity<ProductDto> getProduct(UUID productId) {
        return ResponseEntity.ok(catalogService.product(productId));
    }
}
