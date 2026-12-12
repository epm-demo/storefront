package com.platform.storefront.event;

import com.platform.storefront.service.payload.ProductChangedPayload;
import com.platform.storefront.service.catalog.ProductCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ProductChangedHandler implements EventHandler<ProductChangedPayload> {

    private final ProductCatalogService productCatalogService;

    @Override
    public String eventType() {
        return ProductChangedPayload.EVENT_TYPE;
    }

    @Override
    public Class<ProductChangedPayload> payloadType() {
        return ProductChangedPayload.class;
    }

    @Override
    public void handle(ProductChangedPayload payload) {
        productCatalogService.apply(payload);
    }
}
