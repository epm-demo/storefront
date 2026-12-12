package com.platform.storefront.domain.order;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSortKey;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
@DynamoDbBean
public class OrderItem {

    private String clientId;
    private String orderId;
    private String status;
    private String rejectReason;
    private Instant createdAt;
    private List<OrderLineItem> lines;
    private String total;

    @DynamoDbPartitionKey
    public String getClientId() {
        return clientId;
    }

    @DynamoDbSortKey
    public String getOrderId() {
        return orderId;
    }

    public Optional<String> rejectReason() {
        return Optional.ofNullable(rejectReason);
    }
}
