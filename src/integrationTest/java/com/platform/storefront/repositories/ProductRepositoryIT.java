package com.platform.storefront.repositories;

import static com.platform.storefront.support.ItemFixtures.product;
import static com.platform.storefront.support.ItemFixtures.unplacedProduct;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.service.exceptions.InvalidCursorException;
import com.platform.storefront.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ProductRepositoryIT extends IntegrationTest {

    private static final String FOLDER_ID = "0b6f7c1e-3d0a-4c49-8f53-6a2d1e9b7c40";
    private static final String OTHER_FOLDER_ID = "5d2a9e84-71c3-4f0b-b6e2-c8a14f3d9e27";
    private static final int PAGE_SIZE = 2;

    @Autowired
    private ProductRepository repository;

    @Test
    void createIfAbsent_shouldStoreProduct_whenProductIdIsNew() {
        var product = product(newId(), FOLDER_ID, "Apple");

        var created = repository.createIfAbsent(product);

        assertThat(created).isTrue();
        assertThat(repository.find(product.getProductId())).contains(product);
    }

    @Test
    void createIfAbsent_shouldReturnFalseAndKeepFirst_whenProductIdExists() {
        var first = product(newId(), FOLDER_ID, "Apple");
        repository.createIfAbsent(first);

        var created = repository.createIfAbsent(product(first.getProductId(), OTHER_FOLDER_ID, "Pear"));

        assertThat(created).isFalse();
        assertThat(repository.find(first.getProductId())).contains(first);
    }

    @Test
    void find_shouldReturnEmpty_whenProductMissing() {
        var found = repository.find(newId());

        assertThat(found).isEmpty();
    }

    @Test
    void replaceIfVersion_shouldReplaceProduct_whenStoredVersionMatches() {
        var stored = product(newId(), FOLDER_ID, "Apple");
        repository.createIfAbsent(stored);
        var updated = stored.toBuilder().storefrontName("Green apple").version(2L).build();

        var replaced = repository.replaceIfVersion(updated, 1L);

        assertThat(replaced).isTrue();
        assertThat(repository.find(stored.getProductId())).contains(updated);
    }

    @Test
    void replaceIfVersion_shouldReturnFalse_whenStoredVersionDiffers() {
        var stored = product(newId(), FOLDER_ID, "Apple").toBuilder().version(3L).build();
        repository.createIfAbsent(stored);
        var updated = stored.toBuilder().storefrontName("Green apple").version(3L).build();

        var replaced = repository.replaceIfVersion(updated, 2L);

        assertThat(replaced).isFalse();
        assertThat(repository.find(stored.getProductId())).contains(stored);
    }

    @Test
    void replaceIfVersion_shouldReturnFalse_whenProductMissing() {
        var replaced = repository.replaceIfVersion(product(newId(), FOLDER_ID, "Apple"), 1L);

        assertThat(replaced).isFalse();
    }

    @Test
    void findByFolder_shouldSkipProduct_whenBrowseAttributesAbsent() {
        var listed = product(newId(), FOLDER_ID, "Apple");
        repository.createIfAbsent(listed);
        repository.createIfAbsent(unplacedProduct(newId(), "Banana"));

        var page = repository.findByFolder(FOLDER_ID, 10, Optional.empty());

        assertThat(page.items()).extracting(ProductItem::getProductId).containsExactly(listed.getProductId());
    }

    @Test
    void findByFolder_shouldReturnOnlyProductsOfFolder_whenOtherFoldersHaveProducts() {
        var listed = product(newId(), FOLDER_ID, "Apple");
        repository.createIfAbsent(listed);
        repository.createIfAbsent(product(newId(), OTHER_FOLDER_ID, "Banana"));

        var page = repository.findByFolder(FOLDER_ID, 10, Optional.empty());

        assertThat(page.items()).extracting(ProductItem::getProductId).containsExactly(listed.getProductId());
    }

    @Test
    void findByFolder_shouldPageInNameOrder_whenCursorGiven() {
        List.of("Cherry", "Apple", "Elderberry", "Banana", "Date")
                .forEach(name -> repository.createIfAbsent(product(newId(), FOLDER_ID, name)));

        var pages = allPages(FOLDER_ID);

        assertThat(pages).extracting(page -> page.items().stream().map(ProductItem::getBrowseName).toList())
                .containsExactly(List.of("apple", "banana"), List.of("cherry", "date"), List.of("elderberry"));
    }

    @Test
    void findByFolder_shouldReturnNoCursor_whenLastPageReached() {
        repository.createIfAbsent(product(newId(), FOLDER_ID, "Apple"));

        var page = repository.findByFolder(FOLDER_ID, 10, Optional.empty());

        assertThat(page.nextCursor()).isEmpty();
    }

    @Test
    void findByFolder_shouldRejectCursor_whenCursorBelongsToOtherFolder() {
        List.of("Apple", "Banana", "Cherry")
                .forEach(name -> repository.createIfAbsent(product(newId(), OTHER_FOLDER_ID, name)));
        var foreignCursor = repository.findByFolder(OTHER_FOLDER_ID, PAGE_SIZE, Optional.empty()).nextCursor();

        assertThatThrownBy(() -> repository.findByFolder(FOLDER_ID, PAGE_SIZE, foreignCursor))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void findByFolder_shouldRejectCursor_whenCursorTampered() {
        assertThatThrownBy(() -> repository.findByFolder(FOLDER_ID, PAGE_SIZE, Optional.of("not-a-cursor")))
                .isInstanceOf(InvalidCursorException.class);
    }

    private List<FolderPage> allPages(String folderId) {
        var pages = new ArrayList<FolderPage>();
        var page = repository.findByFolder(folderId, PAGE_SIZE, Optional.empty());
        pages.add(page);
        while (page.nextCursor().isPresent()) {
            page = repository.findByFolder(folderId, PAGE_SIZE, page.nextCursor());
            pages.add(page);
        }
        return pages;
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }
}
