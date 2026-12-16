package com.platform.storefront.domain.client;

import lombok.Data;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey;

@Data
@NoArgsConstructor
@DynamoDbBean
public class ClientItem {

    public static final String BY_SUBJECT_INDEX = "by-subject";
    public static final int LOGIN_LINK_VERSION = 1;

    private String clientId;
    private String email;
    private String name;
    private String priceTypeId;
    private String subjectId;
    private Integer loginLinkPublishedVersion;

    public ClientItem(String clientId, String email, String name, String priceTypeId, String subjectId) {
        this.clientId = clientId;
        this.email = email;
        this.name = name;
        this.priceTypeId = priceTypeId;
        this.subjectId = subjectId;
    }

    @DynamoDbPartitionKey
    public String getClientId() {
        return clientId;
    }

    @DynamoDbSecondaryPartitionKey(indexNames = BY_SUBJECT_INDEX)
    public String getSubjectId() {
        return subjectId;
    }
}
