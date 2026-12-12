package com.platform.storefront.domain.folder;

import lombok.Data;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSortKey;

@Data
@NoArgsConstructor
@DynamoDbBean
public class FolderItem {

    private String pk;
    private String folderId;
    private String name;
    private String parentId;

    public FolderItem(String folderId, String name, String parentId) {
        this.pk = Folders.PARTITION_KEY;
        this.folderId = folderId;
        this.name = name;
        this.parentId = parentId;
    }

    @DynamoDbPartitionKey
    public String getPk() {
        return pk;
    }

    @DynamoDbSortKey
    public String getFolderId() {
        return folderId;
    }
}
