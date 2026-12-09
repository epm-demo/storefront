package com.platform.storefront.repositories;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.order.OrderItem;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.domain.product.ProductItem;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

final class TableSchemas {

    static final TableSchema<FolderItem> FOLDERS = TableSchema.fromBean(FolderItem.class);
    static final TableSchema<ProductItem> PRODUCTS = TableSchema.fromBean(ProductItem.class);
    static final TableSchema<ClientItem> CLIENTS = TableSchema.fromBean(ClientItem.class);
    static final TableSchema<OrderItem> ORDERS = TableSchema.fromBean(OrderItem.class);
    static final TableSchema<OutboxItem> OUTBOX = TableSchema.fromBean(OutboxItem.class);

    private TableSchemas() {}
}
