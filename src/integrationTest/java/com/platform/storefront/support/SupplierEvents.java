package com.platform.storefront.support;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SupplierEvents {

    public static final String PRODUCT_CHANGED = "ProductChanged";
    public static final String CLIENT_CHANGED = "ClientChanged";
    public static final String ORDER_ACCEPTED = "OrderAccepted";
    public static final String ORDER_REJECTED = "OrderRejected";
    public static final int CONTRACT_VERSION = 1;
    public static final String SUPPLIER_PRODUCT_NAME = "SUNFLOWER OIL 1L PET";
    public static final String SUPPLIER_CATEGORY_NAME = "Cooking oils";
    public static final String DEFAULT_PRICE_TYPE_ID = "9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88";
    public static final String WHOLESALE_PRICE_TYPE_ID = "2c6d8f14-9a3e-4b70-85d1-f4e7a0b3c629";
    public static final String BASE_UNIT_ID = "a1d46b3e-2c7f-4e91-8b05-6f3a9d2c7e12";
    public static final String BOX_UNIT_ID = "b7c9e2f0-5a1d-4c38-9e67-0d4b8a3f1c54";

    private static final String OCCURRED_AT = "2026-12-07T09:15:30Z";
    private static final String CATEGORY_ID = "e4a07c19-3b5d-4f82-9c16-1d8b6a2f5e73";
    private static final String CURRENCY = "KZT";

    private SupplierEvents() {}

    public static Map<String, Object> envelope(String eventType, Map<String, ?> payload) {
        return envelope(eventType, CONTRACT_VERSION, payload);
    }

    public static Map<String, Object> envelope(String eventType, int version, Map<String, ?> payload) {
        return Map.of(
                "eventId", UUID.randomUUID().toString(),
                "eventType", eventType,
                "version", version,
                "occurredAt", OCCURRED_AT,
                "payload", payload);
    }

    public static Map<String, Object> clientChanged(String clientId, String name, String email) {
        return Map.of(
                "clientId", clientId,
                "name", name,
                "email", email,
                "priceTypeId", DEFAULT_PRICE_TYPE_ID);
    }

    public static Map<String, Object> orderAccepted(String sourceOrderId, String clientId) {
        return Map.of(
                "orderId", UUID.randomUUID().toString(),
                "sourceOrderId", sourceOrderId,
                "clientId", clientId,
                "currency", CURRENCY,
                "lines", List.of(Map.of(
                        "productId", UUID.randomUUID().toString(),
                        "unitName", "box",
                        "coefficient", "12",
                        "quantity", "2",
                        "unitPrice", "1200.00")));
    }

    public static Map<String, Object> orderRejected(String sourceOrderId, String clientId, String reason) {
        var payload = new HashMap<String, Object>();
        payload.put("orderId", UUID.randomUUID().toString());
        payload.put("sourceOrderId", sourceOrderId);
        payload.put("clientId", clientId);
        payload.put("reason", reason);
        return payload;
    }

    public record ProductChange(String productId, long productVersion, String defaultPrice, boolean hasDefaultPrice,
            String boxCoefficient) {

        public static ProductChange newProduct(String productId) {
            return new ProductChange(productId, 1, "850.00", true, "12");
        }

        public ProductChange withVersion(long version) {
            return new ProductChange(productId, version, defaultPrice, hasDefaultPrice, boxCoefficient);
        }

        public ProductChange withDefaultPrice(String price) {
            return new ProductChange(productId, productVersion, price, hasDefaultPrice, boxCoefficient);
        }

        public ProductChange withoutDefaultPrice() {
            return new ProductChange(productId, productVersion, defaultPrice, false, boxCoefficient);
        }

        public ProductChange withBoxCoefficient(String coefficient) {
            return new ProductChange(productId, productVersion, defaultPrice, hasDefaultPrice, coefficient);
        }

        public Map<String, Object> payload() {
            return Map.of(
                    "productId", productId,
                    "externalId", "SKU-1001",
                    "categoryId", CATEGORY_ID,
                    "categoryName", SUPPLIER_CATEGORY_NAME,
                    "name", SUPPLIER_PRODUCT_NAME,
                    "productVersion", productVersion,
                    "units", List.of(
                            unit(BASE_UNIT_ID, "bottle", "1", true),
                            unit(BOX_UNIT_ID, "box", boxCoefficient, false)),
                    "prices", List.of(
                            price(DEFAULT_PRICE_TYPE_ID, defaultPrice, hasDefaultPrice),
                            price(WHOLESALE_PRICE_TYPE_ID, "790.00", false)));
        }

        public Map<String, Object> envelope() {
            return SupplierEvents.envelope(PRODUCT_CHANGED, payload());
        }

        private static Map<String, Object> unit(String unitId, String name, String coefficient, boolean isBase) {
            return Map.of("unitId", unitId, "name", name, "coefficient", coefficient, "base", isBase);
        }

        private static Map<String, Object> price(String priceTypeId, String price, boolean isDefault) {
            return Map.of("priceTypeId", priceTypeId, "price", price, "defaultPriceType", isDefault);
        }
    }
}
