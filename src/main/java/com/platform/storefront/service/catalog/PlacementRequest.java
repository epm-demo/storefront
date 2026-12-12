package com.platform.storefront.service.catalog;

import java.util.List;

public record PlacementRequest(String productName, String categoryName, List<FolderPath> folders) {}
