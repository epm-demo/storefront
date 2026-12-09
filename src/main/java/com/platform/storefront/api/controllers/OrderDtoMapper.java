package com.platform.storefront.api.controllers;

import com.platform.storefront.domain.order.OrderItem;
import com.platform.storefront.domain.order.OrderLineItem;
import com.platform.storefront.dto.OrderDto;
import com.platform.storefront.dto.OrderLineDto;
import com.platform.storefront.dto.OrderPageDto;
import com.platform.storefront.dto.OrderStatusDto;
import com.platform.storefront.repositories.OrderPage;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class OrderDtoMapper {

    OrderPageDto toPageDto(OrderPage page) {
        var dto = new OrderPageDto(page.items().stream().map(this::toDto).toList());
        page.nextCursor().ifPresent(dto::setNextCursor);
        return dto;
    }

    OrderDto toDto(OrderItem order) {
        var dto = new OrderDto(UUID.fromString(order.getOrderId()), OrderStatusDto.fromValue(order.getStatus()),
                order.getCreatedAt(), order.getLines().stream().map(this::toLineDto).toList());
        order.rejectReason().ifPresent(dto::setRejectReason);
        return dto;
    }

    private OrderLineDto toLineDto(OrderLineItem line) {
        return new OrderLineDto(UUID.fromString(line.getProductId()), line.getUnitName(), line.getCoefficient(),
                line.getQuantity(), line.getUnitPrice());
    }
}
