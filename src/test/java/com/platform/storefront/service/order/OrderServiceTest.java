package com.platform.storefront.service.order;

import static com.platform.storefront.fixture.ItemFixtures.client;
import static com.platform.storefront.fixture.ItemFixtures.outbox;
import static com.platform.storefront.fixture.ItemFixtures.productBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.domain.order.OrderItem;
import com.platform.storefront.domain.order.OrderLineItem;
import com.platform.storefront.domain.order.OrderStatus;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.dto.PlaceOrderLineDto;
import com.platform.storefront.dto.PlaceOrderRequestDto;
import com.platform.storefront.repositories.OrderPage;
import com.platform.storefront.repositories.OrderRepository;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.service.catalog.PriceSelector;
import com.platform.storefront.service.client.CallerResolver;
import com.platform.storefront.service.exceptions.InvalidRequestException;
import com.platform.storefront.service.exceptions.ResourceNotFoundException;
import com.platform.storefront.service.exceptions.UnknownCallerException;
import com.platform.storefront.service.outbox.OutboxWriter;
import com.platform.storefront.service.payload.OrderPlacedPayload;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-10T09:30:00Z");
    private static final String CLIENT_ID = "3b2f6c1e-8d4a-4e7b-9c05-1a6e2d8f4b37";
    private static final String PRICE_TYPE = "wholesale";
    private static final UUID PRODUCT_ID = UUID.fromString("5d3c9a1e-7b2f-4e60-8a4d-2f1b6c9e0a73");
    private static final UUID BOX_UNIT_ID = UUID.fromString("b7c25d8f-3e1a-4f92-9c06-7a4b0e3d8f23");
    private static final UUID OTHER_UNIT_ID = UUID.fromString("a1d46b3e-2c7f-4e91-8b05-6f3a9d2c7e12");

    @Mock
    private CallerResolver callerResolver;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OutboxWriter outboxWriter;

    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderService = new OrderService(callerResolver, productRepository, orderRepository, new PriceSelector(),
                outboxWriter, Clock.fixed(NOW, ZoneOffset.UTC));
        when(callerResolver.currentClient()).thenReturn(client(CLIENT_ID, PRICE_TYPE));
    }

    @Test
    void placeOrder_shouldSnapshotUnitNameCoefficientAndPrice_whenLinesValid() {
        givenProduct(product());
        givenEnvelope();

        orderService.placeOrder(request(line("3")));

        var order = savedOrder();
        assertThat(order.getLines()).hasSize(1);
        var line = order.getLines().get(0);
        assertThat(line.getProductId()).isEqualTo(PRODUCT_ID.toString());
        assertThat(line.getUnitName()).isEqualTo("Box");
        assertThat(line.getCoefficient()).isEqualTo("12");
        assertThat(line.getQuantity()).isEqualTo("3");
        assertThat(line.getUnitPrice()).isEqualTo("960.00");
    }

    @Test
    void placeOrder_shouldSnapshotStorefrontName_whenLinesValid() {
        givenProduct(product());
        givenEnvelope();

        orderService.placeOrder(request(line("1")));

        assertThat(savedOrder().getLines()).extracting(OrderLineItem::getProductName).containsExactly("Sunflower oil");
    }

    @Test
    void placeOrder_shouldKeepSnapshotName_whenProductRenamedAfterPlacement() {
        var product = product();
        givenProduct(product);
        givenEnvelope();
        orderService.placeOrder(request(line("1")));
        var order = savedOrder();

        product.setStorefrontName("Renamed oil");

        assertThat(order.getLines().get(0).getProductName()).isEqualTo("Sunflower oil");
    }

    @Test
    void placeOrder_shouldMultiplyStoredUnitPriceByQuantity_whenCoefficientAboveOne() {
        givenProduct(product());
        givenEnvelope();

        orderService.placeOrder(request(line("3")));

        var order = savedOrder();
        assertThat(order.getLines().get(0).getLineTotal()).isEqualTo("2880.00");
        assertThat(order.getTotal()).isEqualTo("2880.00");
    }

    @Test
    void placeOrder_shouldRoundLineTotalHalfUp_whenQuantityGivesHalfCent() {
        var product = product();
        product.setUnits(List.of(new UnitItem(BOX_UNIT_ID.toString(), "Box", "1", false)));
        product.setPrices(clientPriceOverDefault("0.05"));
        givenProduct(product);
        givenEnvelope();

        orderService.placeOrder(request(line("0.5")));

        var order = savedOrder();
        assertThat(order.getLines().get(0).getLineTotal()).isEqualTo("0.03");
        assertThat(order.getTotal()).isEqualTo("0.03");
    }

    @Test
    void placeOrder_shouldSumLineTotals_whenSeveralLinesGiven() {
        givenProduct(product());
        givenEnvelope();

        orderService.placeOrder(request(line("1"), line("2.5"), line("0.125")));

        var order = savedOrder();
        assertThat(order.getLines()).extracting(OrderLineItem::getLineTotal)
                .containsExactly("960.00", "2400.00",
                        "120.00");
        assertThat(order.getTotal()).isEqualTo("3480.00");
    }

    @Test
    void placeOrder_shouldThrowInvalidRequest_whenLineTotalExceedsMoneyLimit() {
        givenProduct(product());

        assertThatThrownBy(() -> orderService.placeOrder(request(line("999999999"))))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("code")
                .isEqualTo("error.bad-request.line-total-too-large");
        verify(orderRepository, never()).saveWithOutbox(any(), any());
    }

    @Test
    void placeOrder_shouldThrowInvalidRequest_whenOrderTotalExceedsMoneyLimit() {
        var product = product();
        product.setPrices(clientPriceOverDefault("700000000.00"));
        product.setUnits(List.of(new UnitItem(BOX_UNIT_ID.toString(), "Box", "1", false)));
        givenProduct(product);

        assertThatThrownBy(() -> orderService.placeOrder(request(line("9"), line("9"))))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("code")
                .isEqualTo("error.bad-request.order-total-too-large");
        verify(orderRepository, never()).saveWithOutbox(any(), any());
    }

    @Test
    void placeOrder_shouldSaveOrderAndOrderPlacedTogether_whenLinesValid() {
        givenProduct(product());
        var outboxItem = givenEnvelope();

        var orderId = orderService.placeOrder(request(line("3")));

        var order = savedOrder();
        assertThat(order.getOrderId()).isEqualTo(orderId.toString());
        assertThat(order.getClientId()).isEqualTo(CLIENT_ID);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING.name());
        assertThat(order.getCreatedAt()).isEqualTo(NOW);
        var payload = ArgumentCaptor.forClass(Object.class);
        var inOrder = inOrder(outboxWriter, orderRepository);
        inOrder.verify(outboxWriter)
                .envelope(eq(OrderPlacedPayload.EVENT_TYPE),
                        payload.capture());
        inOrder.verify(orderRepository).saveWithOutbox(order, outboxItem);
        var placed = (OrderPlacedPayload) payload.getValue();
        assertThat(placed.sourceOrderId()).isEqualTo(orderId.toString());
        assertThat(placed.clientId()).isEqualTo(UUID.fromString(CLIENT_ID));
        assertThat(placed.lines()).containsExactly(
                new OrderPlacedPayload.Line(PRODUCT_ID, "Box", "12", "3", "960.00"));
    }

    @Test
    void placeOrder_shouldGenerateUuidV7OrderId_whenLinesValid() {
        givenProduct(product());
        givenEnvelope();

        var orderId = orderService.placeOrder(request(line("1")));

        assertThat(orderId.version()).isEqualTo(7);
    }

    @Test
    void placeOrder_shouldPriceEveryLine_whenSeveralLinesGiven() {
        givenProduct(product());
        givenEnvelope();

        orderService.placeOrder(request(line("1"), line("2")));

        assertThat(savedOrder().getLines()).extracting("quantity").containsExactly("1", "2");
    }

    @Test
    void placeOrder_shouldThrowInvalidRequest_whenProductUnknown() {
        when(productRepository.find(PRODUCT_ID.toString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.placeOrder(request(line("1"))))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("code")
                .isEqualTo("error.bad-request.unknown-product");
        verify(orderRepository, never()).saveWithOutbox(any(), any());
    }

    @Test
    void placeOrder_shouldThrowInvalidRequest_whenUnitNotOfProduct() {
        givenProduct(product());
        var foreignUnit = new PlaceOrderLineDto(PRODUCT_ID, OTHER_UNIT_ID, "1");

        assertThatThrownBy(() -> orderService.placeOrder(request(foreignUnit)))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("code")
                .isEqualTo("error.bad-request.unknown-unit");
        verify(orderRepository, never()).saveWithOutbox(any(), any());
    }

    @Test
    void placeOrder_shouldThrowInvalidRequest_whenProductHasNoUnits() {
        var product = product();
        product.setUnits(null);
        givenProduct(product);

        assertThatThrownBy(() -> orderService.placeOrder(request(line("1"))))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("code")
                .isEqualTo("error.bad-request.unknown-unit");
    }

    @Test
    void placeOrder_shouldThrowProductNotListed_whenProductHasClientPriceButNoDefaultPrice() {
        var product = product();
        product.setPrices(List.of(new PriceItem(PRICE_TYPE, "80.00", false)));
        givenProduct(product);

        assertThatThrownBy(() -> orderService.placeOrder(request(line("1"))))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("code")
                .isEqualTo("error.bad-request.product-not-listed");
        verify(orderRepository, never()).saveWithOutbox(any(), any());
    }

    @Test
    void placeOrder_shouldThrowInvalidRequest_whenUnitPriceExceedsMoneyLimit() {
        var product = product();
        product.setPrices(clientPriceOverDefault("900000000.00"));
        givenProduct(product);

        assertThatThrownBy(() -> orderService.placeOrder(request(line("1"))))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("code")
                .isEqualTo("error.bad-request.unit-price-too-large");
        verify(orderRepository, never()).saveWithOutbox(any(), any());
    }

    @Test
    void placeOrder_shouldThrowInvalidRequest_whenRoundingPushesUnitPriceOverMoneyLimit() {
        var product = product();
        product.setUnits(List.of(new UnitItem(BOX_UNIT_ID.toString(), "Box", "1", false)));
        product.setPrices(clientPriceOverDefault("9999999999.995"));
        givenProduct(product);

        assertThatThrownBy(() -> orderService.placeOrder(request(line("1"))))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("code")
                .isEqualTo("error.bad-request.unit-price-too-large");
    }

    @Test
    void placeOrder_shouldUseDefaultPrice_whenClientPriceTypeMissing() {
        var product = product();
        product.setPrices(List.of(new PriceItem("retail", "100.00", true)));
        givenProduct(product);
        givenEnvelope();

        orderService.placeOrder(request(line("1")));

        assertThat(savedOrder().getLines().get(0).getUnitPrice()).isEqualTo("1200.00");
    }

    @Test
    void placeOrder_shouldThrowUnknownCaller_whenCallerNotRegistered() {
        when(callerResolver.currentClient()).thenThrow(new UnknownCallerException());

        assertThatThrownBy(() -> orderService.placeOrder(request(line("1"))))
                .isInstanceOf(UnknownCallerException.class);
        verify(orderRepository, never()).saveWithOutbox(any(), any());
    }

    @Test
    void myOrders_shouldQueryOnlyCallerOrders_whenCursorGiven() {
        var page = new OrderPage(List.of(), Optional.empty());
        when(orderRepository.findByClient(CLIENT_ID, 10, Optional.of("c"))).thenReturn(page);

        assertThat(orderService.myOrders(10, Optional.of("c"))).isSameAs(page);
    }

    @Test
    void myOrder_shouldReturnOrder_whenOrderBelongsToCaller() {
        var order = new OrderItem();
        when(orderRepository.find(CLIENT_ID, "o-1")).thenReturn(Optional.of(order));

        assertThat(orderService.myOrder("o-1")).isSameAs(order);
    }

    @Test
    void myOrder_shouldThrowNotFound_whenOrderMissing() {
        when(orderRepository.find(anyString(), anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.myOrder("o-1")).isInstanceOf(ResourceNotFoundException.class);
    }

    private OrderItem savedOrder() {
        var captor = ArgumentCaptor.forClass(OrderItem.class);
        verify(orderRepository).saveWithOutbox(captor.capture(), any(OutboxItem.class));
        return captor.getValue();
    }

    private OutboxItem givenEnvelope() {
        var item = outbox("out-1", OrderPlacedPayload.EVENT_TYPE);
        when(outboxWriter.envelope(anyString(), any())).thenReturn(item);
        return item;
    }

    private void givenProduct(ProductItem product) {
        when(productRepository.find(PRODUCT_ID.toString())).thenReturn(Optional.of(product));
    }

    private static ProductItem product() {
        return productBuilder(PRODUCT_ID)
                .storefrontName("Sunflower oil")
                .units(List.of(new UnitItem(BOX_UNIT_ID.toString(), "Box", "12", false)))
                .prices(List.of(new PriceItem("retail", "100.00", true), new PriceItem(PRICE_TYPE, "80.00", false)))
                .build();
    }

    private static List<PriceItem> clientPriceOverDefault(String clientPrice) {
        return List.of(new PriceItem("retail", "100.00", true), new PriceItem(PRICE_TYPE, clientPrice, false));
    }

    private static PlaceOrderLineDto line(String quantity) {
        return new PlaceOrderLineDto(PRODUCT_ID, BOX_UNIT_ID, quantity);
    }

    private static PlaceOrderRequestDto request(PlaceOrderLineDto... lines) {
        var request = new PlaceOrderRequestDto();
        for (var line : lines) {
            request.addLinesItem(line);
        }
        return request;
    }
}
