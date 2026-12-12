package com.platform.storefront.service.order;

import com.github.f4b6a3.uuid.UuidCreator;
import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.order.OrderItem;
import com.platform.storefront.domain.order.OrderLineItem;
import com.platform.storefront.domain.order.OrderStatus;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.dto.PlaceOrderLineDto;
import com.platform.storefront.dto.PlaceOrderRequestDto;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.OrderPage;
import com.platform.storefront.repositories.OrderRepository;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.catalog.PriceSelector;
import com.platform.storefront.service.client.CallerResolver;
import com.platform.storefront.service.exceptions.InvalidRequestException;
import com.platform.storefront.service.exceptions.ResourceNotFoundException;
import com.platform.storefront.service.outbox.OutboxWriter;
import com.platform.storefront.service.payload.OrderPlacedPayload;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private static final String ORDER_RESOURCE = "Order";

    private final CallerResolver callerResolver;
    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final PriceSelector priceSelector;
    private final OutboxWriter outboxWriter;
    private final Clock clock;

    public UUID placeOrder(PlaceOrderRequestDto request) {
        var client = callerResolver.currentClient();
        var lines = request.getLines().stream().map(line -> toLine(line, client)).toList();
        var orderId = UuidCreator.getTimeOrderedEpoch();
        var order = OrderItem.builder()
                .clientId(client.getClientId())
                .orderId(orderId.toString())
                .status(OrderStatus.PENDING.name())
                .createdAt(clock.instant())
                .lines(lines)
                .total(orderTotal(lines))
                .build();
        var event = outboxWriter.envelope(OrderPlacedPayload.EVENT_TYPE, toPayload(order));
        orderRepository.saveWithOutbox(order, event);
        log.atInfo()
                .addKeyValue("event", LogEvent.ORDER_PLACED)
                .addKeyValue("clientId", client.getClientId())
                .addKeyValue("orderId", orderId)
                .addKeyValue("lines", lines.size())
                .log("Order placed");
        return orderId;
    }

    public OrderPage myOrders(int limit, Optional<String> cursor) {
        return orderRepository.findByClient(callerResolver.currentClient().getClientId(), limit, cursor);
    }

    public OrderItem myOrder(String orderId) {
        return orderRepository.find(callerResolver.currentClient().getClientId(), orderId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_RESOURCE, orderId));
    }

    private OrderLineItem toLine(PlaceOrderLineDto line, ClientItem client) {
        var productId = line.getProductId().toString();
        var product = productRepository.find(productId)
                .orElseThrow(() -> InvalidRequestException.unknownProduct(productId));
        var unit = findUnit(product, line.getUnitId().toString());
        var coefficient = new BigDecimal(unit.getCoefficient());
        var unitPrice = priceSelector.basePrice(product, client.getPriceTypeId())
                .map(basePrice -> priceSelector.unitPrice(basePrice, coefficient))
                .orElseThrow(() -> InvalidRequestException.productNotAvailable(productId));
        if (!priceSelector.fitsMoneyLimit(unitPrice)) {
            throw InvalidRequestException.unitPriceTooLarge(productId, unit.getUnitId());
        }
        var lineTotal = priceSelector.lineTotal(unitPrice, new BigDecimal(line.getQuantity()));
        if (!priceSelector.fitsMoneyLimit(lineTotal)) {
            throw InvalidRequestException.lineTotalTooLarge(productId, unit.getUnitId());
        }
        return new OrderLineItem(productId, product.getStorefrontName(), unit.getName(), unit.getCoefficient(),
                line.getQuantity(), unitPrice.toPlainString(), lineTotal.toPlainString());
    }

    private String orderTotal(List<OrderLineItem> lines) {
        var total = lines.stream()
                .map(line -> new BigDecimal(line.getLineTotal()))
                .reduce(BigDecimal.ZERO,
                        BigDecimal::add);
        if (!priceSelector.fitsMoneyLimit(total)) {
            throw InvalidRequestException.orderTotalTooLarge();
        }
        return total.toPlainString();
    }

    private static UnitItem findUnit(ProductItem product, String unitId) {
        return Optional.ofNullable(product.getUnits())
                .orElse(List.of())
                .stream()
                .filter(unit -> unit.getUnitId().equals(unitId))
                .findFirst()
                .orElseThrow(() -> InvalidRequestException.unknownUnit(product.getProductId(), unitId));
    }

    private static OrderPlacedPayload toPayload(OrderItem order) {
        var lines = order.getLines()
                .stream()
                .map(line -> new OrderPlacedPayload.Line(UUID.fromString(line.getProductId()), line.getUnitName(),
                        line.getCoefficient(), line.getQuantity(), line.getUnitPrice()))
                .toList();
        return new OrderPlacedPayload(order.getOrderId(), UUID.fromString(order.getClientId()), lines);
    }
}
