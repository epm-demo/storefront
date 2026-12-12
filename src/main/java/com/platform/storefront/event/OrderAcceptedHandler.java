package com.platform.storefront.event;

import com.platform.storefront.service.payload.OrderAcceptedPayload;
import com.platform.storefront.service.order.OrderDecisionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class OrderAcceptedHandler implements EventHandler<OrderAcceptedPayload> {

    private final OrderDecisionService orderDecisionService;

    @Override
    public String eventType() {
        return OrderAcceptedPayload.EVENT_TYPE;
    }

    @Override
    public Class<OrderAcceptedPayload> payloadType() {
        return OrderAcceptedPayload.class;
    }

    @Override
    public void handle(OrderAcceptedPayload payload) {
        orderDecisionService.accept(payload);
    }
}
