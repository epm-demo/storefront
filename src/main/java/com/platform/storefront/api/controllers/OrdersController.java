package com.platform.storefront.api.controllers;

import com.platform.storefront.api.OrdersApi;
import com.platform.storefront.api.controllers.mappers.OrderDtoMapper;
import com.platform.storefront.dto.OrderDto;
import com.platform.storefront.dto.OrderPageDto;
import com.platform.storefront.dto.OrderReferenceDto;
import com.platform.storefront.dto.PlaceOrderRequestDto;
import com.platform.storefront.service.order.OrderService;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class OrdersController implements OrdersApi {

    private final OrderService orderService;
    private final OrderDtoMapper mapper;

    @Override
    public ResponseEntity<OrderReferenceDto> placeOrder(PlaceOrderRequestDto placeOrderRequestDto) {
        return ResponseEntity.accepted().body(new OrderReferenceDto(orderService.placeOrder(placeOrderRequestDto)));
    }

    @Override
    public ResponseEntity<OrderPageDto> listOrders(Integer limit, String cursor) {
        var page = orderService.myOrders(limit, Optional.ofNullable(cursor));
        return ResponseEntity.ok(mapper.toPageDto(page));
    }

    @Override
    public ResponseEntity<OrderDto> getOrder(UUID orderId) {
        return ResponseEntity.ok(mapper.toDto(orderService.myOrder(orderId.toString())));
    }
}
