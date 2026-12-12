package com.platform.storefront.fixture;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ItemFixtures {

    private ItemFixtures() {}

    public static ProductItem.ProductItemBuilder productBuilder(UUID productId) {
        return ProductItem.builder().productId(productId.toString());
    }

    public static ProductItem browsableProduct(UUID productId, String name, String description, String folderId,
            long version) {
        return productBuilder(productId)
                .storefrontName(name)
                .description(description)
                .folderId(folderId)
                .version(version)
                .browseFolderId(folderId)
                .browseName(name)
                .build();
    }

    public static ProductItem productWithPrices(PriceItem... prices) {
        return ProductItem.builder().prices(List.of(prices)).build();
    }

    public static ProductItem productWithoutPrices() {
        return ProductItem.builder().prices(null).build();
    }

    public static ClientItem client(String clientId) {
        var client = new ClientItem();
        client.setClientId(clientId);
        return client;
    }

    public static ClientItem client(String clientId, String priceTypeId) {
        var client = client(clientId);
        client.setPriceTypeId(priceTypeId);
        return client;
    }

    public static OutboxItem outbox(String outboxId, String eventType) {
        return new OutboxItem(outboxId, eventType, "{\"a\":1}", Instant.EPOCH);
    }
}
