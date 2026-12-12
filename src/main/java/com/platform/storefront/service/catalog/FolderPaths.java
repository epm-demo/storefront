package com.platform.storefront.service.catalog;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import com.platform.storefront.domain.folder.FolderItem;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class FolderPaths {

    private static final String SEPARATOR = " > ";

    private FolderPaths() {}

    static List<FolderPath> of(List<FolderItem> folders) {
        var foldersById = folders.stream().collect(toMap(FolderItem::getFolderId, identity()));
        return folders.stream()
                .map(folder -> new FolderPath(folder.getFolderId(), pathOf(folder, foldersById)))
                .sorted(Comparator.comparing(FolderPath::path))
                .toList();
    }

    private static String pathOf(FolderItem folder, Map<String, FolderItem> foldersById) {
        var names = new ArrayDeque<String>();
        var current = Optional.of(folder);
        while (current.isPresent() && names.size() < foldersById.size()) {
            names.addFirst(current.get().getName());
            current = Optional.ofNullable(foldersById.get(current.get().getParentId()));
        }
        return String.join(SEPARATOR, names);
    }
}
