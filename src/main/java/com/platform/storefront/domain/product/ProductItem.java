package com.platform.storefront.domain.product;

import java.util.List;
import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondarySortKey;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
@DynamoDbBean
public class ProductItem {

    public static final String BY_FOLDER_INDEX = "by-folder";

    private String productId;
    private String originalName;
    private String storefrontName;
    private String description;
    private String folderId;
    private List<UnitItem> units;
    private List<PriceItem> prices;
    private Long version;
    private String browseFolderId;
    private String browseName;

    @DynamoDbPartitionKey
    public String getProductId() {
        return productId;
    }

    @DynamoDbSecondaryPartitionKey(indexNames = BY_FOLDER_INDEX)
    public String getBrowseFolderId() {
        return browseFolderId;
    }

    @DynamoDbSecondarySortKey(indexNames = BY_FOLDER_INDEX)
    public String getBrowseName() {
        return browseName;
    }

    public Optional<String> browseFolderId() {
        return Optional.ofNullable(browseFolderId);
    }

    public Optional<String> browseName() {
        return Optional.ofNullable(browseName);
    }
}
