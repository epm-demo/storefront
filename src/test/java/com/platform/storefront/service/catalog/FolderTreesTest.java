package com.platform.storefront.service.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.cache.CachedFolder;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.folder.Folders;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FolderTreesTest {

    private static final UUID GROCERY = UUID.fromString("0b7e4f2a-1c3d-4e5f-8a9b-6c7d8e9f0a1b");
    private static final UUID OILS = UUID.fromString("c2a8e6d4-3f1b-4a5c-9d7e-8b0f2a4c6e81");
    private static final UUID DRINKS = UUID.fromString("7e1d3b59-4a2c-4f68-9b0e-5c8a1d7f3e24");

    @Test
    void assemble_shouldNestChildrenUnderParentsSortedByName_whenFoldersAreFlat() {
        var folders = List.of(
                new FolderItem(OILS.toString(), "Oils", GROCERY.toString()),
                new FolderItem(GROCERY.toString(), "Grocery", Folders.ROOT_ID),
                new FolderItem(DRINKS.toString(), "Drinks", Folders.ROOT_ID));

        var tree = FolderTrees.assemble(folders);

        assertThat(tree).extracting(CachedFolder::name).containsExactly("Drinks", "Grocery");
        assertThat(tree.get(1).children()).extracting(CachedFolder::id).containsExactly(OILS);
        assertThat(tree.get(0).children()).isEmpty();
    }

    @Test
    void assemble_shouldReturnEmpty_whenNoFolders() {
        assertThat(FolderTrees.assemble(List.of())).isEmpty();
    }

    @Test
    void contains_shouldReturnTrue_whenFolderIsNested() {
        var tree = FolderTrees.assemble(List.of(
                new FolderItem(GROCERY.toString(), "Grocery", Folders.ROOT_ID),
                new FolderItem(OILS.toString(), "Oils", GROCERY.toString())));

        assertThat(FolderTrees.contains(tree, OILS)).isTrue();
    }

    @Test
    void contains_shouldReturnFalse_whenFolderIsUnknown() {
        var tree = FolderTrees.assemble(List.of(new FolderItem(GROCERY.toString(), "Grocery", Folders.ROOT_ID)));

        assertThat(FolderTrees.contains(tree, DRINKS)).isFalse();
    }
}
