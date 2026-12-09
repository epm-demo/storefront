package com.platform.storefront.support;

import com.github.f4b6a3.uuid.UuidCreator;
import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.order.OrderItem;
import com.platform.storefront.domain.order.OrderLineItem;
import com.platform.storefront.domain.order.OrderStatus;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ItemFixtures {

    public static final String PRICE_TYPE_ID = "7a1c3e52-0d7b-4b8e-9a51-2f4b9c6d0e11";

    private ItemFixtures() {}

    public static ClientItem client(String clientId, String subjectId) {
        return new ClientItem(clientId, clientId + "@example.com", "Client " + clientId, PRICE_TYPE_ID, subjectId);
    }

    public static ProductItem product(String productId, String folderId, String name) {
        return unplacedProductBuilder(productId, name)
                .folderId(folderId)
                .browseFolderId(folderId)
                .browseName(name)
                .build();
    }

    public static ProductItem unplacedProduct(String productId, String name) {
        return unplacedProductBuilder(productId, name).build();
    }

    private static ProductItem.ProductItemBuilder unplacedProductBuilder(String productId, String name) {
        return ProductItem.builder()
                .productId(productId)
                .originalName(name)
                .storefrontName(name)
                .description("Description of " + name)
                .units(List.of(new UnitItem(UUID.randomUUID().toString(), "piece", "1", true)))
                .prices(List.of(new PriceItem(PRICE_TYPE_ID, "100.00", true)))
                .version(1L);
    }

    public static String newOrderId() {
        return UuidCreator.getTimeOrderedEpoch().toString();
    }

    public static OrderItem pendingOrder(String clientId, String orderId) {
        return OrderItem.builder()
                .clientId(clientId)
                .orderId(orderId)
                .status(OrderStatus.PENDING.name())
                .createdAt(Instant.parse("2026-01-15T10:00:00Z"))
                .lines(List.of(new OrderLineItem(UUID.randomUUID().toString(), "box", "12", "2", "1200.00")))
                .build();
    }

    public static OutboxItem outbox(String eventType) {
        return new OutboxItem(UUID.randomUUID().toString(), eventType, "{\"eventType\":\"" + eventType + "\"}",
                Instant.parse("2026-01-15T10:00:00Z"));
    }
}
