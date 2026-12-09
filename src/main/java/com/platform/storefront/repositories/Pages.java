package com.platform.storefront.repositories;

import software.amazon.awssdk.core.pagination.sync.SdkIterable;
import software.amazon.awssdk.enhanced.dynamodb.model.Page;

final class Pages {

    private Pages() {}

    static <T> Page<T> first(SdkIterable<Page<T>> pages) {
        return pages.iterator().next();
    }
}
