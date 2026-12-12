package com.platform.storefront.service.order;

import com.platform.storefront.domain.order.OrderStatus;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.OrderRepository;
import com.platform.storefront.service.payload.OrderAcceptedPayload;
import com.platform.storefront.service.payload.OrderRejectedPayload;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderDecisionService {

    private final OrderRepository orderRepository;

    public void accept(OrderAcceptedPayload accepted) {
        decide(accepted.clientId(), accepted.sourceOrderId(), OrderStatus.ACCEPTED, Optional.empty());
    }

    public void reject(OrderRejectedPayload rejected) {
        decide(rejected.clientId(), rejected.sourceOrderId(), OrderStatus.REJECTED, rejected.rejectReason());
    }

    private void decide(UUID clientId, String orderId, OrderStatus status, Optional<String> reason) {
        var isApplied = orderRepository.decide(clientId.toString(), orderId, status, reason);
        log.atInfo()
                .addKeyValue("event", isApplied ? LogEvent.ORDER_DECIDED : LogEvent.ORDER_DECISION_IGNORED)
                .addKeyValue("clientId", clientId)
                .addKeyValue("orderId", orderId)
                .addKeyValue("status", status)
                .log(isApplied ? "Order decision applied" : "Order is missing or no longer pending");
    }
}
