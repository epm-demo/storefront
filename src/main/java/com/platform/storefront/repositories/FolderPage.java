package com.platform.storefront.repositories;

import com.platform.storefront.domain.product.ProductItem;
import java.util.List;
import java.util.Optional;

public record FolderPage(List<ProductItem> items, Optional<String> nextCursor) {}
