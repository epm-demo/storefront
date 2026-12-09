package com.platform.storefront.ai;

import com.platform.storefront.service.catalog.FolderPath;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

record NumberedTree(List<FolderPath> folders) {

    private static final Comparator<FolderPath> BY_PATH = Comparator.comparing(FolderPath::path)
            .thenComparing(FolderPath::folderId);

    NumberedTree {
        folders = folders.stream().sorted(BY_PATH).toList();
    }

    boolean isEmpty() {
        return folders.isEmpty();
    }

    List<String> ids() {
        return IntStream.rangeClosed(1, folders.size()).mapToObj(String::valueOf).toList();
    }

    Optional<String> folderIdOf(int number) {
        if (number < 1 || number > folders.size()) {
            return Optional.empty();
        }
        return Optional.of(folders.get(number - 1).folderId());
    }
}
