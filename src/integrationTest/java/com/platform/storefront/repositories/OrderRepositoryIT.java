package com.platform.storefront.repositories;

import static com.platform.storefront.support.ItemFixtures.newOrderId;
import static com.platform.storefront.support.ItemFixtures.outbox;
import static com.platform.storefront.support.ItemFixtures.pendingOrder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.platform.storefront.domain.order.OrderItem;
import com.platform.storefront.domain.order.OrderStatus;
import com.platform.storefront.service.exceptions.InvalidCursorException;
import com.platform.storefront.support.IntegrationTest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.services.dynamodb.model.CancellationReason;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

class OrderRepositoryIT extends IntegrationTest {

    private static final String CLIENT_ID = "c0a8f2d4-6b1e-4e3a-9d7c-1f2e3d4c5b6a";
    private static final String OTHER_CLIENT_ID = "e4b7d1a2-8c3f-4a6e-b9d0-7a6b5c4d3e2f";
    private static final int ORDER_COUNT = 3;
    private static final String REJECT_REASON = "Product discontinued";
    private static final String CONDITIONAL_CHECK_FAILED = "ConditionalCheckFailed";

    @Autowired
    private OrderRepository repository;

    @Autowired
    private OutboxRepository outboxRepository;

    @Test
    void saveWithOutbox_shouldWriteOrderAndOutboxTogether_whenOrderIsNew() {
        var order = pendingOrder(CLIENT_ID, newOrderId());
        var event = outbox("OrderPlaced");

        repository.saveWithOutbox(order, event);

        assertThat(repository.find(CLIENT_ID, order.getOrderId())).contains(order);
        assertThat(outboxRepository.findDueBatch(Instant.now(), 10)).containsExactly(event);
    }

    @Test
    void saveWithOutbox_shouldWriteNeither_whenOrderIdExists() {
        var first = pendingOrder(CLIENT_ID, newOrderId());
        var firstEvent = outbox("OrderPlaced");
        repository.saveWithOutbox(first, firstEvent);
        var duplicate = first.toBuilder().lines(List.of()).build();

        var failure = catchThrowable(() -> repository.saveWithOutbox(duplicate, outbox("OrderPlaced")));

        assertThat(failure).isInstanceOf(TransactionCanceledException.class);
        assertThat(((TransactionCanceledException) failure).cancellationReasons())
                .extracting(CancellationReason::code)
                .first()
                .isEqualTo(CONDITIONAL_CHECK_FAILED);
        assertThat(repository.find(CLIENT_ID, first.getOrderId())).contains(first);
        assertThat(outboxRepository.findDueBatch(Instant.now(), 10)).containsExactly(firstEvent);
    }

    @Test
    void find_shouldReturnEmpty_whenOrderBelongsToOtherClient() {
        var order = pendingOrder(OTHER_CLIENT_ID, newOrderId());
        repository.saveWithOutbox(order, outbox("OrderPlaced"));

        var found = repository.find(CLIENT_ID, order.getOrderId());

        assertThat(found).isEmpty();
    }

    @Test
    void decide_shouldSetStatusAndKeepOrder_whenOrderPending() {
        var order = pendingOrder(CLIENT_ID, newOrderId());
        repository.saveWithOutbox(order, outbox("OrderPlaced"));

        var applied = repository.decide(CLIENT_ID, order.getOrderId(), OrderStatus.REJECTED,
                Optional.of(REJECT_REASON));

        assertThat(applied).isTrue();
        assertThat(repository.find(CLIENT_ID, order.getOrderId()))
                .contains(order.toBuilder().status(OrderStatus.REJECTED.name()).rejectReason(REJECT_REASON).build());
    }

    @Test
    void decide_shouldReturnFalse_whenOrderNotPending() {
        var order = pendingOrder(CLIENT_ID, newOrderId());
        repository.saveWithOutbox(order, outbox("OrderPlaced"));
        repository.decide(CLIENT_ID, order.getOrderId(), OrderStatus.ACCEPTED, Optional.empty());

        var applied = repository.decide(CLIENT_ID, order.getOrderId(), OrderStatus.REJECTED,
                Optional.of(REJECT_REASON));

        assertThat(applied).isFalse();
        assertThat(repository.find(CLIENT_ID, order.getOrderId()))
                .map(OrderItem::getStatus)
                .contains(OrderStatus.ACCEPTED.name());
    }

    @Test
    void decide_shouldReturnFalseAndCreateNothing_whenOrderMissing() {
        var orderId = newOrderId();

        var applied = repository.decide(CLIENT_ID, orderId, OrderStatus.ACCEPTED, Optional.empty());

        assertThat(applied).isFalse();
        assertThat(repository.find(CLIENT_ID, orderId)).isEmpty();
    }

    @Test
    void decide_shouldThrowIllegalArgument_whenStatusIsPending() {
        var order = pendingOrder(CLIENT_ID, newOrderId());
        repository.saveWithOutbox(order, outbox("OrderPlaced"));

        assertThatThrownBy(() -> repository.decide(CLIENT_ID, order.getOrderId(), OrderStatus.PENDING,
                Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(repository.find(CLIENT_ID, order.getOrderId())).contains(order);
    }

    @Test
    void findByClient_shouldReturnNewestFirst_whenSeveralOrders() {
        var orderIds = IntStream.range(0, ORDER_COUNT).mapToObj(index -> newOrderId()).toList();
        List.of(orderIds.get(1), orderIds.get(2), orderIds.get(0))
                .forEach(orderId -> repository.saveWithOutbox(pendingOrder(CLIENT_ID, orderId), outbox("OrderPlaced")));

        var page = repository.findByClient(CLIENT_ID, 10, Optional.empty());

        assertThat(page.items()).extracting(OrderItem::getOrderId)
                .containsExactly(orderIds.get(2), orderIds.get(1), orderIds.get(0));
    }

    @Test
    void findByClient_shouldPageNewestFirst_whenCursorGiven() {
        var orderIds = IntStream.range(0, ORDER_COUNT).mapToObj(index -> newOrderId()).toList();
        orderIds.forEach(orderId -> repository.saveWithOutbox(pendingOrder(CLIENT_ID, orderId), outbox("OrderPlaced")));

        var pages = allPages(CLIENT_ID);

        assertThat(pages).extracting(page -> page.items().stream().map(OrderItem::getOrderId).toList())
                .containsExactly(List.of(orderIds.get(2), orderIds.get(1)), List.of(orderIds.get(0)));
    }

    @Test
    void findByClient_shouldExcludeOtherClients_whenOrdersOfSeveralClientsExist() {
        var own = pendingOrder(CLIENT_ID, newOrderId());
        repository.saveWithOutbox(own, outbox("OrderPlaced"));
        repository.saveWithOutbox(pendingOrder(OTHER_CLIENT_ID, newOrderId()), outbox("OrderPlaced"));

        var page = repository.findByClient(CLIENT_ID, 10, Optional.empty());

        assertThat(page.items()).containsExactly(own);
    }

    @Test
    void findByClient_shouldRejectCursor_whenCursorBelongsToOtherClient() {
        IntStream.range(0, ORDER_COUNT)
                .forEach(index -> repository.saveWithOutbox(pendingOrder(OTHER_CLIENT_ID, newOrderId()),
                        outbox("OrderPlaced")));
        var foreignCursor = repository.findByClient(OTHER_CLIENT_ID, 2, Optional.empty()).nextCursor();

        assertThatThrownBy(() -> repository.findByClient(CLIENT_ID, 2, foreignCursor))
                .isInstanceOf(InvalidCursorException.class);
    }

    private List<OrderPage> allPages(String clientId) {
        var pages = new ArrayList<OrderPage>();
        var page = repository.findByClient(clientId, 2, Optional.empty());
        pages.add(page);
        while (page.nextCursor().isPresent()) {
            page = repository.findByClient(clientId, 2, page.nextCursor());
            pages.add(page);
        }
        return pages;
    }
}
