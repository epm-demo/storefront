package com.platform.storefront.tracing;

import static com.platform.storefront.support.ItemFixtures.newClient;
import static com.platform.storefront.support.ItemFixtures.product;
import static com.platform.storefront.support.SupplierEvents.BASE_UNIT_ID;
import static com.platform.storefront.support.SupplierEvents.DEFAULT_PRICE_TYPE_ID;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.domain.product.PriceItem;
import com.platform.storefront.domain.product.UnitItem;
import com.platform.storefront.event.outbox.OutboxPublishScheduler;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.repositories.ProductRepository;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.MessageBus;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@AutoConfigureTracing
@ExtendWith(OutputCaptureExtension.class)
class TracePropagationIT extends IntegrationTest {

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String INCOMING_TRACEPARENT = "00-" + TRACE_ID + "-00f067aa0ba902b7-01";
    private static final Pattern TRACEPARENT = Pattern.compile("00-([0-9a-f]{32})-[0-9a-f]{16}-[0-9a-f]{2}");
    private static final Pattern TRACE_ID_FIELD = Pattern.compile("\"traceId\":\"([0-9a-f]{32})\"");
    private static final String FOLDER_ID = FolderIds.of(Folders.ROOT_ID, "Cooking oils");

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OutboxPublishScheduler outboxPublishScheduler;

    private ClientItem client;
    private String productId;

    @BeforeEach
    void setUp() {
        client = newClient(DEFAULT_PRICE_TYPE_ID);
        clientRepository.save(client);
        productId = UUID.randomUUID().toString();
        productRepository.createIfAbsent(product(productId, FOLDER_ID, "Sunflower oil",
                List.of(new UnitItem(BASE_UNIT_ID, "bottle", "1", true)),
                List.of(new PriceItem(DEFAULT_PRICE_TYPE_ID, "850.00", true))));
    }

    @Test
    void placeOrder_shouldPublishRequestTraceId_whenTraceparentHeaderSent() {
        var result = placeOrder(Optional.of(INCOMING_TRACEPARENT));
        assertThat(result).hasStatus(HttpStatus.ACCEPTED);

        var published = publishedTraceparent();

        assertThat(traceIdOf(published)).isEqualTo(TRACE_ID);
    }

    @Test
    void placeOrder_shouldPublishNewTraceId_whenNoTraceparentHeader(CapturedOutput output) {
        var result = placeOrder(Optional.empty());
        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
        var orderId = body(result).get("orderId").asString();

        var published = publishedTraceparent();

        assertThat(traceIdOf(published)).isNotEqualTo("0".repeat(32))
                .isEqualTo(orderPlacedLogTraceId(output, orderId));
    }

    private MvcTestResult placeOrder(Optional<String> traceparent) {
        var request = mvc.post()
                .uri("/orders")
                .with(asClient(client))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Map.of("lines",
                        List.of(Map.of("productId", productId, "unitId", BASE_UNIT_ID, "quantity", "1")))));
        traceparent.ifPresent(value -> request.header("traceparent", value));
        return request.exchange();
    }

    private String publishedTraceparent() {
        outboxPublishScheduler.publishPendingEvents();
        var message = awaitMessages(MessageBus.SUPPLY_QUEUE).getFirst();
        var attribute = message.messageAttributes().get("traceparent");
        assertThat(attribute).as("published message carries a traceparent attribute").isNotNull();
        return attribute.stringValue();
    }

    private static String traceIdOf(String traceparent) {
        var matcher = TRACEPARENT.matcher(traceparent);
        assertThat(matcher.matches()).as("W3C traceparent: %s", traceparent).isTrue();
        return matcher.group(1);
    }

    private static String orderPlacedLogTraceId(CapturedOutput output, String orderId) {
        var line = output.getAll()
                .lines()
                .filter(candidate -> candidate.contains("Order placed") && candidate.contains(orderId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No 'Order placed' log line for " + orderId));
        var matcher = TRACE_ID_FIELD.matcher(line);
        assertThat(matcher.find()).as("log line has a traceId: %s", line).isTrue();
        return matcher.group(1);
    }
}
