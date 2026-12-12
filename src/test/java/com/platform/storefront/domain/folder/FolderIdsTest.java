package com.platform.storefront.domain.folder;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FolderIdsTest {

    private static final String PARENT_ID = "6c1f0e2d-4b3a-4a59-8e7d-2c1b0a9f8e7d";

    @Test
    void of_shouldReturnSameId_whenNamesDifferOnlyInCaseAndSpaces() {
        var canonical = FolderIds.of(PARENT_ID, "Fresh Fruit");

        var variant = FolderIds.of(PARENT_ID, "  fresh \t  FRUIT ");

        assertThat(variant).isEqualTo(canonical);
    }

    @Test
    void of_shouldReturnDifferentIds_whenParentsDiffer() {
        var underRoot = FolderIds.of(Folders.ROOT_ID, "Fruit");

        var underParent = FolderIds.of(PARENT_ID, "Fruit");

        assertThat(underParent).isNotEqualTo(underRoot);
    }

    @Test
    void of_shouldReturnDifferentIds_whenNamesDiffer() {
        var fruit = FolderIds.of(PARENT_ID, "Fruit");

        var vegetables = FolderIds.of(PARENT_ID, "Vegetables");

        assertThat(vegetables).isNotEqualTo(fruit);
    }

    @Test
    void of_shouldReturnSameId_whenNamesDifferOnlyInUnicodeCompatibilityForm() {
        var plain = FolderIds.of(PARENT_ID, "Fruit 2");

        var fullWidth = FolderIds.of(PARENT_ID, "Ｆｒｕｉｔ ２");

        assertThat(fullWidth).isEqualTo(plain);
    }
}
