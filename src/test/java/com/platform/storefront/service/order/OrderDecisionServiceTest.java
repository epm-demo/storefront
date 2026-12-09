package com.platform.storefront.service.order;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.domain.order.OrderStatus;
import com.platform.storefront.repositories.OrderRepository;
import com.platform.storefront.service.payload.OrderAcceptedPayload;
import com.platform.storefront.service.payload.OrderRejectedPayload;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderDecisionServiceTest {

    private static final UUID CLIENT_ID = UUID.fromString("3b2f6c1e-8d4a-4e7b-9c05-1a6e2d8f4b37");
    private static final String ORDER_ID = "018f4c2e-9a1b-7c3d-8e5f-6a7b8c9d0e1f";
    private static final String REASON = "Delivery area not served";

    @Mock
    private OrderRepository orderRepository;

    @InjectMocks
    private OrderDecisionService orderDecisionService;

    @Test
    void accept_shouldDecideOrderAsAcceptedWithoutReason_whenOrderPending() {
        givenDecisionApplied(true);

        orderDecisionService.accept(accepted());

        verify(orderRepository).decide(CLIENT_ID.toString(), ORDER_ID, OrderStatus.ACCEPTED, Optional.empty());
    }

    @Test
    void accept_shouldConsumeQuietly_whenOrderUnknownOrAlreadyDecided() {
        givenDecisionApplied(false);

        orderDecisionService.accept(accepted());

        verify(orderRepository).decide(CLIENT_ID.toString(), ORDER_ID, OrderStatus.ACCEPTED, Optional.empty());
    }

    @Test
    void reject_shouldDecideOrderAsRejectedWithReason_whenReasonGiven() {
        givenDecisionApplied(true);

        orderDecisionService.reject(new OrderRejectedPayload(ORDER_ID, CLIENT_ID, REASON));

        verify(orderRepository).decide(CLIENT_ID.toString(), ORDER_ID, OrderStatus.REJECTED, Optional.of(REASON));
    }

    @Test
    void reject_shouldDecideOrderWithoutReason_whenReasonMissing() {
        givenDecisionApplied(true);

        orderDecisionService.reject(new OrderRejectedPayload(ORDER_ID, CLIENT_ID, null));

        verify(orderRepository).decide(CLIENT_ID.toString(), ORDER_ID, OrderStatus.REJECTED, Optional.empty());
    }

    @Test
    void reject_shouldConsumeQuietly_whenOrderAlreadyDecided() {
        givenDecisionApplied(false);

        orderDecisionService.reject(new OrderRejectedPayload(ORDER_ID, CLIENT_ID, REASON));

        verify(orderRepository).decide(CLIENT_ID.toString(), ORDER_ID, OrderStatus.REJECTED, Optional.of(REASON));
    }

    private void givenDecisionApplied(boolean isApplied) {
        when(orderRepository.decide(anyString(), anyString(), any(), any())).thenReturn(isApplied);
    }

    private static OrderAcceptedPayload accepted() {
        return new OrderAcceptedPayload(UUID.fromString("7c1d9e3f-2a4b-4c6d-8e0f-1a2b3c4d5e6f"), ORDER_ID, CLIENT_ID,
                List.of(new OrderAcceptedPayload.Line(UUID.fromString("5d3c9a1e-7b2f-4e60-8a4d-2f1b6c9e0a73"), "box",
                        "12", "2", "1200.00")));
    }
}
