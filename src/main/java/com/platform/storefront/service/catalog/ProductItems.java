package com.platform.storefront.service.catalog;

import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.service.payload.ProductChangedPayload;
import java.util.Locale;

final class ProductItems {

    private ProductItems() {}

    static ProductItem created(ProductChangedPayload change, Placement placement, String folderId) {
        var placed = ProductItem.builder()
                .productId(change.productId().toString())
                .storefrontName(placement.storefrontName())
                .description(placement.description())
                .folderId(folderId)
                .build();
        return refreshed(placed, change);
    }

    static ProductItem refreshed(ProductItem stored, ProductChangedPayload change) {
        return stored.toBuilder()
                .originalName(change.name())
                .units(change.units().stream().map(ProductItems::unit).toList())
                .prices(change.prices().stream().map(ProductItems::price).toList())
                .version(change.productVersion())
                .browseFolderId(stored.getFolderId())
                .browseName(change.hasDefaultPrice() ? sortKey(stored.getStorefrontName()) : null)
                .build();
    }

    static String sortKey(String storefrontName) {
        return storefrontName.toLowerCase(Locale.ROOT);
    }

    private static UnitItem unit(ProductChangedPayload.Unit unit) {
        return new UnitItem(unit.unitId().toString(), unit.name(), unit.coefficient(), unit.base());
    }

    private static PriceItem price(ProductChangedPayload.Price price) {
        return new PriceItem(price.priceTypeId().toString(), price.price(), price.defaultPriceType());
    }
}
