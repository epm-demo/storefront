package com.platform.storefront.service.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.folder.FolderItem;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FolderPathsTest {

    private static final String ROOT_ID = "root";
    private static final String GROCERY_ID = "grocery";
    private static final String OILS_ID = "oils";
    private static final String DRINKS_ID = "drinks";

    @Test
    void of_shouldReturnEmpty_whenNoFolders() {
        var paths = FolderPaths.of(List.of());

        assertThat(paths).isEmpty();
    }

    @Test
    void of_shouldJoinAncestorNames_whenFolderIsNested() {
        var folders = List.of(new FolderItem(OILS_ID, "Oils", GROCERY_ID),
                new FolderItem(GROCERY_ID, "Grocery", ROOT_ID));

        var paths = FolderPaths.of(folders);

        assertThat(paths).contains(new FolderPath(OILS_ID, "Grocery > Oils"));
    }

    @Test
    void of_shouldSortByPath_whenSeveralFolders() {
        var folders = List.of(new FolderItem(OILS_ID, "Oils", GROCERY_ID),
                new FolderItem(DRINKS_ID, "Drinks", ROOT_ID),
                new FolderItem(GROCERY_ID, "Grocery", ROOT_ID));

        var paths = FolderPaths.of(folders);

        assertThat(paths).extracting(FolderPath::path).containsExactly("Drinks", "Grocery", "Grocery > Oils");
    }

    @Test
    void of_shouldUseOwnName_whenParentIsNotInTree() {
        var folders = List.of(new FolderItem(OILS_ID, "Oils", "missing-parent"));

        var paths = FolderPaths.of(folders);

        assertThat(paths).containsExactly(new FolderPath(OILS_ID, "Oils"));
    }

    @Test
    void of_shouldStopAtTreeSize_whenParentLinksFormCycle() {
        var folders = List.of(new FolderItem(OILS_ID, "Oils", GROCERY_ID),
                new FolderItem(GROCERY_ID, "Grocery", OILS_ID));

        var paths = FolderPaths.of(folders);

        assertThat(paths).containsExactly(new FolderPath(OILS_ID, "Grocery > Oils"),
                new FolderPath(GROCERY_ID, "Oils > Grocery"));
    }
}
