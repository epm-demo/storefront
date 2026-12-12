package com.platform.storefront.api;

import static com.platform.storefront.support.ItemFixtures.newClient;
import static com.platform.storefront.support.ItemFixtures.newOrderId;
import static com.platform.storefront.support.ItemFixtures.outbox;
import static com.platform.storefront.support.ItemFixtures.pendingOrder;
import static com.platform.storefront.support.ItemFixtures.product;
import static com.platform.storefront.support.SupplierEvents.BASE_UNIT_ID;
import static com.platform.storefront.support.SupplierEvents.BOX_UNIT_ID;
import static com.platform.storefront.support.SupplierEvents.DEFAULT_PRICE_TYPE_ID;
import static com.platform.storefront.support.SupplierEvents.ORDER_ACCEPTED;
import static com.platform.storefront.support.SupplierEvents.ORDER_REJECTED;
import static com.platform.storefront.support.SupplierEvents.WHOLESALE_PRICE_TYPE_ID;
import static com.platform.storefront.support.SupplierEvents.envelope;
import static com.platform.storefront.support.SupplierEvents.orderAccepted;
import static com.platform.storefront.support.SupplierEvents.orderRejected;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.domain.order.OrderItem;
import com.platform.storefront.domain.order.OrderStatus;
import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.ProductItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.event.outbox.OutboxPublishScheduler;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.repositories.OrderRepository;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.MessageBus;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import tools.jackson.databind.JsonNode;

class OrderFlowIT extends IntegrationTest {

    private static final String FOLDER_ID = FolderIds.of(Folders.ROOT_ID, "Cooking oils");
    private static final String REJECT_REASON = "Product discontinued";
    private static final String ORDERS_URI = "/orders";
    private static final String ORDER_URI = "/orders/{orderId}";

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OutboxPublishScheduler outboxPublishScheduler;

    private ClientItem client;
    private String productId;

    @BeforeEach
    void setUp() {
        client = newClient(WHOLESALE_PRICE_TYPE_ID);
        clientRepository.save(client);
        productId = UUID.randomUUID().toString();
        productRepository.createIfAbsent(product(productId, FOLDER_ID, "Sunflower oil",
                List.of(new UnitItem(BASE_UNIT_ID, "bottle", "1", true), new UnitItem(BOX_UNIT_ID, "box", "12", false)),
                List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID, "850.00", true),
                        new PriceItem(WHOLESALE_PRICE_TYPE_ID, "790.25", false))));
    }

    @Test
    void placeOrder_shouldAnswer202AndPublishOrderPlaced_whenLinesValid() {
        var result = placeOrder(productId, BOX_UNIT_ID, "2");
        var orderId = body(result).get("orderId").asString();

        outboxPublishScheduler.publishPendingEvents();

        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
        var message = awaitMessages(MessageBus.SUPPLY_QUEUE);
        assertThat(message).hasSize(1);
        assertThat(message.getFirst().messageAttributes().get(MessageBus.EVENT_TYPE_ATTRIBUTE).stringValue())
                .isEqualTo("OrderPlaced");
        var envelope = json(message.getFirst().body());
        assertThat(envelope.propertyNames()).containsExactlyInAnyOrder("eventId", "eventType", "version",
                "occurredAt", "payload");
        assertThat(UUID.fromString(envelope.get("eventId").asString())).isNotNull();
        assertThat(Instant.parse(envelope.get("occurredAt").asString())).isNotNull();
        assertThat(List.of(envelope.get("eventType").asString(), envelope.get("version").asInt()))
                .containsExactly("OrderPlaced", 1);
        assertThat(envelope.get("payload")).isEqualTo(jsonMapper.valueToTree(Map.of(
                "sourceOrderId", orderId,
                "clientId", client.getClientId(),
                "lines", List.of(Map.of(
                        "productId", productId,
                        "unitName", "box",
                        "coefficient", "12",
                        "quantity", "2",
                        "unitPrice", "9483.00")))));
    }

    @Test
    void placeOrder_shouldStorePendingOrderWithOutboxItem_whenLinesValid() {
        var result = placeOrder(productId, BASE_UNIT_ID, "3");
        var orderId = body(result).get("orderId").asString();

        var stored = orderRepository.find(client.getClientId(), orderId);

        assertThat(stored).map(OrderItem::getStatus).contains(OrderStatus.PENDING.name());
        assertThat(tables.items(DynamoDbTables.OUTBOX))
                .singleElement()
                .satisfies(item -> assertThat(item.get("eventType").s()).isEqualTo("OrderPlaced"));
    }

    @Test
    void placeOrder_shouldUpdateStatusFromSupplyDecisions_whenOrderAcceptedThenRejectedArrive() {
        var acceptedOrderId = placeAndPublish();
        var placed = json(awaitMessages(MessageBus.SUPPLY_QUEUE).getFirst().body()).get("payload");
        publishEvent(envelope(ORDER_ACCEPTED, orderAccepted(placed.get("sourceOrderId").asString(),
                placed.get("clientId").asString())));
        var accepted = awaitOrderStatus(acceptedOrderId, OrderStatus.ACCEPTED);

        var rejectedOrderId = placeAndPublish();
        var secondPlaced = json(awaitMessages(MessageBus.SUPPLY_QUEUE).getFirst().body()).get("payload");
        publishEvent(envelope(ORDER_REJECTED, orderRejected(secondPlaced.get("sourceOrderId").asString(),
                secondPlaced.get("clientId").asString(), REJECT_REASON)));
        var rejected = awaitOrderStatus(rejectedOrderId, OrderStatus.REJECTED);

        assertThat(List.of(accepted.get("status").asString(), rejected.get("rejectReason").asString()))
                .containsExactly(OrderStatus.ACCEPTED.name(), REJECT_REASON);
    }

    @Test
    void placeOrder_shouldAnswer400_whenProductUnknown() {
        var result = placeOrder(UUID.randomUUID().toString(), BOX_UNIT_ID, "2");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void placeOrder_shouldStoreNothing_whenProductUnknown() {
        placeOrder(UUID.randomUUID().toString(), BOX_UNIT_ID, "2");

        assertThat(List.of(tables.items(DynamoDbTables.ORDERS), tables.items(DynamoDbTables.OUTBOX)))
                .allMatch(List::isEmpty);
    }

    @Test
    void placeOrder_shouldAnswer400_whenUnitUnknown() {
        var result = placeOrder(productId, UUID.randomUUID().toString(), "2");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void placeOrder_shouldAnswer400_whenProductHasNoPriceForCaller() {
        var unpricedId = UUID.randomUUID().toString();
        productRepository.createIfAbsent(product(unpricedId, FOLDER_ID, "Olive oil",
                List.of(new UnitItem(BASE_UNIT_ID, "bottle", "1", true)),
                List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID, "850.00", false))));

        var result = placeOrder(unpricedId, BASE_UNIT_ID, "1");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void placeOrder_shouldAnswer400ProductNotListed_whenProductHasCallerPriceButNoDefaultPrice() {
        var unlistedId = UUID.randomUUID().toString();
        productRepository.createIfAbsent(product(unlistedId, FOLDER_ID, "Olive oil",
                List.of(new UnitItem(BASE_UNIT_ID, "bottle", "1", true)),
                List.of(new PriceItem(WHOLESALE_PRICE_TYPE_ID, "790.00", false))));

        var result = placeOrder(unlistedId, BASE_UNIT_ID, "1");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result.getResponse().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(body(result).get("detail").asString())
                .isEqualTo("Product " + unlistedId + " is not listed in the catalog and cannot be ordered.");
        assertThat(orderRepository.findByClient(client.getClientId(), 10, Optional.empty()).items()).isEmpty();
    }

    @Test
    void placeOrder_shouldAnswer400WithBundleMessage_whenQuantityNotPositive() {
        var result = placeOrder(productId, BOX_UNIT_ID, "0");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(body(result).get("detail").asString()).isEqualTo("Invalid request field: lines[0].quantity.");
    }

    @Test
    void placeOrder_shouldAnswer400WithBundleMessage_whenProductIdMalformed() {
        var result = placeOrder("not-a-uuid", BOX_UNIT_ID, "1");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(body(result).get("detail").asString())
                .isEqualTo("The request body is malformed or contains an invalid value.");
    }

    @Test
    void placeOrder_shouldAnswer400AndStoreNothing_whenUnitPriceExceedsMoneyLimit() {
        var hugeId = UUID.randomUUID().toString();
        productRepository.createIfAbsent(product(hugeId, FOLDER_ID, "Gold oil",
                List.of(new UnitItem(BOX_UNIT_ID, "box", "1000000000", false)),
                List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID, "850.00", true))));

        var result = placeOrder(hugeId, BOX_UNIT_ID, "1");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(body(result).get("detail").asString())
                .isEqualTo("The unit price of product " + hugeId + ", unit " + BOX_UNIT_ID
                        + " exceeds the supported limit.");
        assertThat(orderRepository.findByClient(client.getClientId(), 10, Optional.empty()).items()).isEmpty();
    }

    @Test
    void listOrders_shouldReturnNewestFirstWithCursor_whenClientHasOrders() {
        var oldest = placeOrderId();
        var middle = placeOrderId();
        var newest = placeOrderId();

        var firstPage = body(listOrders(2, Optional.empty()));
        var secondPage = body(listOrders(2, Optional.of(firstPage.get("nextCursor").asString())));

        assertThat(List.of(orderIds(firstPage), orderIds(secondPage)))
                .containsExactly(List.of(newest, middle), List.of(oldest));
    }

    @Test
    void listOrders_shouldOmitNextCursor_whenPageIsLast() {
        placeOrderId();

        var page = body(listOrders(2, Optional.empty()));

        assertThat(page.propertyNames()).containsExactly("items");
    }

    @Test
    void listOrders_shouldShowOnlyCallersOrders_whenOtherClientsHaveOrders() {
        var ownOrderId = placeOrderId();
        orderRepository.saveWithOutbox(pendingOrder(UUID.randomUUID().toString(), newOrderId()),
                outbox("OrderPlaced"));

        var result = listOrders(20, Optional.empty());

        assertThat(orderIds(body(result))).containsExactly(ownOrderId);
    }

    @Test
    void getOrder_shouldReturnPlacedLines_whenOrderPending() {
        var orderId = placeOrderId();

        var result = get(asClient(client), ORDER_URI, orderId);

        assertThat(result).hasStatus(HttpStatus.OK);
        var order = body(result);
        assertThat(List.of(order.get("id").asString(), order.get("status").asString()))
                .containsExactly(orderId, OrderStatus.PENDING.name());
        assertThat(order.get("lines")).isEqualTo(jsonMapper.valueToTree(List.of(orderLine("Sunflower oil"))));
    }

    @Test
    void getOrder_shouldReturnProductNameLineTotalAndTotal_whenOrderPlaced() {
        var orderId = placeOrderId();

        var order = body(get(asClient(client), ORDER_URI, orderId));

        assertThat(order.get("total").asString()).isEqualTo("18966.00");
        assertThat(order.get("lines")).isEqualTo(jsonMapper.valueToTree(List.of(orderLine("Sunflower oil"))));
    }

    @Test
    void listOrders_shouldReturnProductNameLineTotalAndTotal_whenOrderPlaced() {
        placeOrderId();

        var order = body(listOrders(10, Optional.empty())).get("items").get(0);

        assertThat(order.get("total").asString()).isEqualTo("18966.00");
        assertThat(order.get("lines")).isEqualTo(jsonMapper.valueToTree(List.of(orderLine("Sunflower oil"))));
    }

    @Test
    void getOrder_shouldKeepOldProductName_whenProductRenamedAfterPlacement() {
        var orderId = placeOrderId();

        renameProduct("Renamed oil");

        var single = body(get(asClient(client), ORDER_URI, orderId));
        var listed = body(listOrders(10, Optional.empty())).get("items").get(0);
        assertThat(List.of(single.get("lines").get(0).get("productName").asString(),
                listed.get("lines").get(0).get("productName").asString()))
                .containsExactly("Sunflower oil", "Sunflower oil");
        assertThat(productRepository.find(productId)).map(ProductItem::getStorefrontName).contains("Renamed oil");
    }

    @Test
    void getOrder_shouldOmitRejectReason_whenOrderNotRejected() {
        var orderId = placeOrderId();

        var order = body(get(asClient(client), ORDER_URI, orderId));

        assertThat(order.propertyNames()).doesNotContain("rejectReason");
    }

    private void renameProduct(String newName) {
        tables.client()
                .updateItem(UpdateItemRequest.builder()
                        .tableName(DynamoDbTables.PRODUCTS)
                        .key(Map.of("productId", AttributeValue.fromS(productId)))
                        .updateExpression("SET storefrontName = :name")
                        .expressionAttributeValues(Map.of(":name", AttributeValue.fromS(newName)))
                        .build());
    }

    private Map<String, String> orderLine(String productName) {
        return Map.of(
                "productId", productId,
                "productName", productName,
                "unitName", "box",
                "coefficient", "12",
                "quantity", "2",
                "unitPrice", "9483.00",
                "lineTotal", "18966.00");
    }

    private MvcTestResult placeOrder(String lineProductId, String unitId, String quantity) {
        return post(asClient(client),
                Map.of("lines", List.of(Map.of("productId", lineProductId, "unitId", unitId, "quantity", quantity))),
                ORDERS_URI);
    }

    private String placeOrderId() {
        return body(placeOrder(productId, BOX_UNIT_ID, "2")).get("orderId").asString();
    }

    private String placeAndPublish() {
        var orderId = placeOrderId();
        outboxPublishScheduler.publishPendingEvents();
        return orderId;
    }

    private MvcTestResult listOrders(int limit, Optional<String> cursor) {
        var request = mvc.get()
                .uri(ORDERS_URI)
                .with(asClient(client))
                .param("limit", Integer.toString(limit));
        cursor.ifPresent(value -> request.param("cursor", value));
        return request.exchange();
    }

    private JsonNode awaitOrderStatus(String orderId, OrderStatus status) {
        return await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> body(get(asClient(client), ORDER_URI, orderId)),
                        order -> status.name().equals(order.get("status").asString()));
    }

    private static List<String> orderIds(JsonNode page) {
        return StreamSupport.stream(page.get("items").spliterator(), false)
                .map(order -> order.get("id").asString())
                .toList();
    }
}
