package com.platform.storefront.repositories;

import com.platform.storefront.config.DynamoDbProperties;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.folder.Folders;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;

@Repository
@RequiredArgsConstructor
public class FolderRepository {

    private final DynamoDbEnhancedClient dynamoDb;
    private final DynamoDbProperties properties;

    public List<FolderItem> findAll() {
        var allFolders = QueryConditional.keyEqualTo(key -> key.partitionValue(Folders.PARTITION_KEY));
        return table().query(allFolders).items().stream().toList();
    }

    public boolean exists(String folderId) {
        var key = Key.builder().partitionValue(Folders.PARTITION_KEY).sortValue(folderId).build();
        return table().getItem(request -> request.key(key).consistentRead(true)) != null;
    }

    public boolean createIfAbsent(FolderItem folder) {
        return ConditionalWrites.put(table(), folder, ConditionalWrites.attributeNotExists("folderId"));
    }

    private DynamoDbTable<FolderItem> table() {
        return dynamoDb.table(properties.tables().folders(), TableSchemas.FOLDERS);
    }
}
