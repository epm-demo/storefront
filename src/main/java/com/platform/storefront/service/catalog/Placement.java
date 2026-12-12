package com.platform.storefront.service.catalog;

import java.util.List;

public sealed interface Placement permits Placement.ExistingFolderPlacement, Placement.NewFolderPlacement {

    String storefrontName();

    String description();

    record ExistingFolderPlacement(String storefrontName, String description, String folderId) implements Placement {}

    record NewFolderPlacement(String storefrontName, String description, String parentFolderId, List<String> segments)
            implements
                Placement {}
}
