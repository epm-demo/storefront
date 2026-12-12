package com.platform.storefront.service.catalog;

import static java.util.stream.Collectors.groupingBy;

import com.platform.storefront.cache.CachedFolder;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.folder.Folders;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class FolderTrees {

    private FolderTrees() {}

    static List<CachedFolder> assemble(List<FolderItem> folders) {
        var childrenByParent = folders.stream().collect(groupingBy(FolderItem::getParentId));
        return childrenOf(Folders.ROOT_ID, childrenByParent);
    }

    static boolean contains(List<CachedFolder> tree, UUID folderId) {
        return tree.stream()
                .anyMatch(folder -> folder.id().equals(folderId) || contains(folder.children(), folderId));
    }

    private static List<CachedFolder> childrenOf(String parentId, Map<String, List<FolderItem>> childrenByParent) {
        return childrenByParent.getOrDefault(parentId, List.of())
                .stream()
                .sorted(Comparator.comparing(FolderItem::getName))
                .map(folder -> new CachedFolder(
                        UUID.fromString(folder.getFolderId()),
                        folder.getName(),
                        childrenOf(folder.getFolderId(), childrenByParent)))
                .toList();
    }
}
