package com.platform.storefront.service.catalog;

public class ConcurrentProductUpdateException extends RuntimeException {

    public ConcurrentProductUpdateException(String productId, long expectedVersion) {
        super("Product %s changed concurrently; version %d is no longer current".formatted(productId, expectedVersion));
    }

    public ConcurrentProductUpdateException(String productId) {
        super("Product %s was reported as created concurrently but cannot be read".formatted(productId));
    }
}
