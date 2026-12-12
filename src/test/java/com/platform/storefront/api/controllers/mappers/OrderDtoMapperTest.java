package com.platform.storefront.api.controllers.mappers;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.order.OrderItem;
import com.platform.storefront.domain.order.OrderLineItem;
import com.platform.storefront.domain.order.OrderStatus;
import com.platform.storefront.dto.OrderStatusDto;
import com.platform.storefront.repositories.OrderPage;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderDtoMapperTest {

    private static final UUID ORDER_ID = UUID.fromString("0198a1c2-3d4e-7f50-8a6b-7c8d9e0f1a2b");
    private static final UUID PRODUCT_ID = UUID.fromString("5d3c9a1e-7b2f-4e60-8a4d-2f1b6c9e0a73");
    private static final Instant CREATED_AT = Instant.parse("2026-03-10T09:30:00Z");

    private final OrderDtoMapper mapper = new OrderDtoMapper();

    @Test
    void toDto_shouldMapProductNameLineTotalAndTotal_whenOrderHasLines() {
        var dto = mapper.toDto(order());

        assertThat(dto.getId()).isEqualTo(ORDER_ID);
        assertThat(dto.getStatus()).isEqualTo(OrderStatusDto.PENDING);
        assertThat(dto.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(dto.getTotal()).isEqualTo("1920.00");
        assertThat(dto.getLines()).singleElement().satisfies(line -> {
            assertThat(line.getProductId()).isEqualTo(PRODUCT_ID);
            assertThat(line.getProductName()).isEqualTo("Sunflower oil");
            assertThat(line.getUnitName()).isEqualTo("box");
            assertThat(line.getCoefficient()).isEqualTo("12");
            assertThat(line.getQuantity()).isEqualTo("2");
            assertThat(line.getUnitPrice()).isEqualTo("960.00");
            assertThat(line.getLineTotal()).isEqualTo("1920.00");
        });
    }

    @Test
    void toPageDto_shouldMapEveryOrderWithTotalsAndCursor_whenPageHasNext() {
        var dto = mapper.toPageDto(new OrderPage(List.of(order(), order()), Optional.of("next")));

        assertThat(dto.getItems()).hasSize(2).allSatisfy(order -> assertThat(order.getTotal()).isEqualTo("1920.00"));
        assertThat(dto.getNextCursor()).isEqualTo("next");
    }

    @Test
    void toDto_shouldMapRejectReason_whenOrderRejected() {
        var rejected = order().toBuilder().status(OrderStatus.REJECTED.name()).rejectReason("Discontinued").build();

        var dto = mapper.toDto(rejected);

        assertThat(dto.getRejectReason()).isEqualTo("Discontinued");
    }

    private static OrderItem order() {
        return OrderItem.builder()
                .clientId(UUID.randomUUID().toString())
                .orderId(ORDER_ID.toString())
                .status(OrderStatus.PENDING.name())
                .createdAt(CREATED_AT)
                .lines(List.of(new OrderLineItem(PRODUCT_ID.toString(), "Sunflower oil", "box", "12", "2", "960.00",
                        "1920.00")))
                .total("1920.00")
                .build();
    }
}
