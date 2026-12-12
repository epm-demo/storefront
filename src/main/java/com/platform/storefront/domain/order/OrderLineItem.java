package com.platform.storefront.domain.order;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;

@Data
@NoArgsConstructor
@AllArgsConstructor
@DynamoDbBean
public class OrderLineItem {

    private String productId;
    private String productName;
    private String unitName;
    private String coefficient;
    private String quantity;
    private String unitPrice;
    private String lineTotal;
}
