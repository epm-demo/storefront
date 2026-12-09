package com.platform.storefront.event;

import com.platform.storefront.service.payload.OrderRejectedPayload;
import com.platform.storefront.service.order.OrderDecisionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class OrderRejectedHandler implements EventHandler<OrderRejectedPayload> {

    private final OrderDecisionService orderDecisionService;

    @Override
    public String eventType() {
        return OrderRejectedPayload.EVENT_TYPE;
    }

    @Override
    public Class<OrderRejectedPayload> payloadType() {
        return OrderRejectedPayload.class;
    }

    @Override
    public void handle(OrderRejectedPayload payload) {
        orderDecisionService.reject(payload);
    }
}
