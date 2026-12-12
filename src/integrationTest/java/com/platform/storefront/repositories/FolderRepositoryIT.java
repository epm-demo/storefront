package com.platform.storefront.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

class FolderRepositoryIT extends IntegrationTest {

    private static final int FOLDERS_BEYOND_ONE_PAGE = 300;
    private static final int LONG_NAME_LENGTH = 4_000;

    @Autowired
    private FolderRepository repository;

    @Test
    void createIfAbsent_shouldReturnTrue_whenFolderIdIsNew() {
        var folder = folder("Fruit", Folders.ROOT_ID);

        var created = repository.createIfAbsent(folder);

        assertThat(created).isTrue();
    }

    @Test
    void createIfAbsent_shouldReturnFalseAndKeepFirst_whenFolderIdExists() {
        var first = folder("Fruit", Folders.ROOT_ID);
        var duplicate = new FolderItem(first.getFolderId(), " FRUIT ", Folders.ROOT_ID);
        repository.createIfAbsent(first);

        var created = repository.createIfAbsent(duplicate);

        assertThat(created).isFalse();
        assertThat(repository.findAll()).singleElement().extracting(FolderItem::getName).isEqualTo("Fruit");
    }

    @Test
    void findAll_shouldReturnEmptyList_whenNoFolders() {
        var folders = repository.findAll();

        assertThat(folders).isEmpty();
    }

    @Test
    void findAll_shouldReturnEveryFolder_whenTreeSpansSeveralPages() {
        var stored = IntStream.range(0, FOLDERS_BEYOND_ONE_PAGE)
                .mapToObj(index -> folder(longName(index), Folders.ROOT_ID))
                .toList();
        stored.forEach(repository::createIfAbsent);
        assertThat(firstRawPageIsTruncated()).isTrue();

        var folders = repository.findAll();

        assertThat(folders).extracting(FolderItem::getFolderId)
                .containsExactlyInAnyOrderElementsOf(stored.stream().map(FolderItem::getFolderId).toList());
    }

    private boolean firstRawPageIsTruncated() {
        var response = tables.client()
                .query(request -> request
                        .tableName(DynamoDbTables.FOLDERS)
                        .keyConditionExpression("pk = :pk")
                        .expressionAttributeValues(Map.of(":pk", AttributeValue.fromS(Folders.PARTITION_KEY))));
        return response.hasLastEvaluatedKey() && !response.lastEvaluatedKey().isEmpty();
    }

    private static FolderItem folder(String name, String parentId) {
        return new FolderItem(FolderIds.of(parentId, name), name, parentId);
    }

    private static String longName(int index) {
        return "Folder " + index + " " + "x".repeat(LONG_NAME_LENGTH);
    }
}
