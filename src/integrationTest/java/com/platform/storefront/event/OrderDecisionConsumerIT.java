package com.platform.storefront.event;

import static com.platform.storefront.support.ItemFixtures.newOrderId;
import static com.platform.storefront.support.ItemFixtures.outbox;
import static com.platform.storefront.support.ItemFixtures.pendingOrder;
import static com.platform.storefront.support.SupplierEvents.ORDER_ACCEPTED;
import static com.platform.storefront.support.SupplierEvents.ORDER_REJECTED;
import static com.platform.storefront.support.SupplierEvents.envelope;
import static com.platform.storefront.support.SupplierEvents.orderAccepted;
import static com.platform.storefront.support.SupplierEvents.orderRejected;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.platform.storefront.domain.order.OrderItem;
import com.platform.storefront.domain.order.OrderStatus;
import com.platform.storefront.repositories.OrderRepository;
import com.platform.storefront.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OrderDecisionConsumerIT extends IntegrationTest {

    private static final String REJECT_REASON = "Product discontinued";

    @Autowired
    private OrderRepository orderRepository;

    private String clientId;
    private OrderItem pending;

    @BeforeEach
    void setUp() {
        clientId = UUID.randomUUID().toString();
        pending = pendingOrder(clientId, newOrderId());
        orderRepository.saveWithOutbox(pending, outbox("OrderPlaced"));
    }

    @Test
    void orderAccepted_shouldMarkOrderAccepted_whenOrderPending() {
        publishEvent(envelope(ORDER_ACCEPTED, orderAccepted(pending.getOrderId(), clientId)));

        var decided = awaitStatus(OrderStatus.ACCEPTED);

        assertThat(decided).isEqualTo(pending.toBuilder().status(OrderStatus.ACCEPTED.name()).build());
    }

    @Test
    void orderRejected_shouldStoreReason_whenOrderPending() {
        publishEvent(envelope(ORDER_REJECTED, orderRejected(pending.getOrderId(), clientId, REJECT_REASON)));

        var decided = awaitStatus(OrderStatus.REJECTED);

        assertThat(decided).isEqualTo(
                pending.toBuilder().status(OrderStatus.REJECTED.name()).rejectReason(REJECT_REASON).build());
    }

    @Test
    void orderRejected_shouldMarkOrderRejectedWithoutReason_whenSupplierGaveNone() {
        publishEvent(envelope(ORDER_REJECTED, orderRejected(pending.getOrderId(), clientId, null)));

        var decided = awaitStatus(OrderStatus.REJECTED);

        assertThat(decided.rejectReason()).isEmpty();
    }

    @Test
    void orderAccepted_shouldChangeNothing_whenDeliveredTwice() {
        var body = publishEvent(envelope(ORDER_ACCEPTED, orderAccepted(pending.getOrderId(), clientId)));
        var accepted = awaitStatus(OrderStatus.ACCEPTED);
        awaitConsumed();

        bus.publish(ORDER_ACCEPTED, body);

        awaitConsumed();
        assertThat(orderRepository.find(clientId, pending.getOrderId())).contains(accepted);
    }

    @Test
    void orderRejected_shouldChangeNothing_whenOrderAlreadyAccepted() {
        publishEvent(envelope(ORDER_ACCEPTED, orderAccepted(pending.getOrderId(), clientId)));
        var accepted = awaitStatus(OrderStatus.ACCEPTED);
        awaitConsumed();

        publishEvent(envelope(ORDER_REJECTED, orderRejected(pending.getOrderId(), clientId, REJECT_REASON)));

        awaitConsumed();
        assertThat(orderRepository.find(clientId, pending.getOrderId())).contains(accepted);
    }

    @Test
    void orderRejected_shouldKeepFirstReason_whenRejectedAgainWithOtherReason() {
        publishEvent(envelope(ORDER_REJECTED, orderRejected(pending.getOrderId(), clientId, REJECT_REASON)));
        var rejected = awaitStatus(OrderStatus.REJECTED);
        awaitConsumed();

        publishEvent(envelope(ORDER_REJECTED, orderRejected(pending.getOrderId(), clientId, "Unknown product")));

        awaitConsumed();
        assertThat(orderRepository.find(clientId, pending.getOrderId())).contains(rejected);
    }

    @Test
    void orderAccepted_shouldConsumeWithoutCreatingOrder_whenOrderUnknown() {
        var unknownOrderId = newOrderId();

        publishEvent(envelope(ORDER_ACCEPTED, orderAccepted(unknownOrderId, clientId)));

        awaitConsumed();
        assertThat(orderRepository.find(clientId, unknownOrderId)).isEmpty();
    }

    private OrderItem awaitStatus(OrderStatus status) {
        return await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> orderRepository.find(clientId, pending.getOrderId()),
                        order -> order.map(OrderItem::getStatus).filter(status.name()::equals).isPresent())
                .orElseThrow();
    }
}
