package com.platform.storefront.config.security;

import static com.platform.storefront.support.ItemFixtures.PRICE_TYPE_ID;
import static com.platform.storefront.support.ItemFixtures.newClient;
import static com.platform.storefront.support.ItemFixtures.newOrderId;
import static com.platform.storefront.support.ItemFixtures.outbox;
import static com.platform.storefront.support.ItemFixtures.pendingOrder;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.repositories.OrderRepository;
import com.platform.storefront.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

class SecurityIT extends IntegrationTest {

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private OrderRepository orderRepository;

    private ClientItem caller;

    @BeforeEach
    void setUp() {
        caller = newClient(PRICE_TYPE_ID);
        clientRepository.save(caller);
    }

    @Test
    void listOrders_shouldAnswer401_whenTokenMissing() {
        var result = mvc.get().uri("/orders").exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void listOrders_shouldAnswer401_whenTokenNotAJwt() {
        var result = mvc.get().uri("/orders").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt").exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void getFolderTree_shouldAnswer403_whenSubjectUnknown() {
        var result = get(asSubject(UUID.randomUUID().toString()), "/folders");

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void placeOrder_shouldAnswer403_whenSubjectUnknown() {
        var result = post(asSubject(UUID.randomUUID().toString()),
                Map.of("lines", List.of(Map.of(
                        "productId", UUID.randomUUID().toString(),
                        "unitId", UUID.randomUUID().toString(),
                        "quantity", "1"))),
                "/orders");

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void getOrder_shouldAnswer404_whenOrderBelongsToAnotherClient() {
        var otherClientOrder = pendingOrder(UUID.randomUUID().toString(), newOrderId());
        orderRepository.saveWithOutbox(otherClientOrder, outbox("OrderPlaced"));

        var result = get(asClient(caller), "/orders/{orderId}", otherClientOrder.getOrderId());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }
}
