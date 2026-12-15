package com.platform.storefront.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.services.blocking.MessageService;
import com.platform.storefront.ai.StubbedClaude;
import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.service.catalog.PlacementRequest;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.SupplierEvents;
import com.platform.storefront.support.SupplierEvents.ProductChange;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@AutoConfigureTracing
@ExtendWith(OutputCaptureExtension.class)
class StorefrontQueueTracingIT extends IntegrationTest {

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String TRACEPARENT = "00-" + TRACE_ID + "-00f067aa0ba902b7-01";
    private static final String PRODUCT_STORED = "Product stored";
    private static final String ADVISOR_ATTEMPT = "Product placement attempt finished";
    private static final Pattern TRACE_ID_FIELD = Pattern.compile("\"traceId\":\"([0-9a-f]{32})\"");

    @MockitoBean
    private MessageService messages;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private AiProperties aiProperties;

    @BeforeEach
    void routeAdvisorThroughStubbedClaude() {
        var advisor = StubbedClaude.advisor(context);
        when(placementAdvisor.advise(any()))
                .thenAnswer(invocation -> advisor.advise(invocation.<PlacementRequest>getArgument(0)));
        when(messages.create(any(MessageCreateParams.class)))
                .thenAnswer(invocation -> StubbedClaude.newFolderAnswer(aiProperties, "Folder " + UUID.randomUUID()));
    }

    @Test
    void onMessage_shouldLogIncomingTraceId_whenTraceparentPresent(CapturedOutput output) {
        var lines = consume(output, Map.of("traceparent", TRACEPARENT));

        assertThat(lines).anySatisfy(line -> assertThat(line).contains(ADVISOR_ATTEMPT))
                .allSatisfy(line -> assertThat(traceIdOf(line)).isEqualTo(TRACE_ID));
    }

    @Test
    void onMessage_shouldUseNewTraceId_whenNextMessageHasNoTraceparent(CapturedOutput output) {
        consume(output, Map.of("traceparent", TRACEPARENT));

        var lines = consume(output, Map.of());

        assertThat(lines).anySatisfy(line -> assertThat(line).contains(ADVISOR_ATTEMPT))
                .allSatisfy(line -> assertThat(traceIdOf(line)).isNotEqualTo(TRACE_ID)
                        .isNotEqualTo("0".repeat(32)));
    }

    private List<String> consume(CapturedOutput output, Map<String, String> attributes) {
        var logStart = output.getAll().length();
        var product = ProductChange.newProduct(UUID.randomUUID().toString());
        var envelope = product.envelope();
        bus.publish(SupplierEvents.PRODUCT_CHANGED, jsonMapper.writeValueAsString(envelope), attributes);
        return await().atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> linesFor(output.getAll().substring(logStart), product.productId()),
                        lines -> lines.stream().anyMatch(line -> line.contains(PRODUCT_STORED)));
    }

    private static List<String> linesFor(String log, String productId) {
        return log.lines()
                .filter(line -> line.contains(productId) || line.contains(ADVISOR_ATTEMPT))
                .toList();
    }

    private static String traceIdOf(String line) {
        var matcher = TRACE_ID_FIELD.matcher(line);
        assertThat(matcher.find()).as("log line has a traceId: %s", line).isTrue();
        return matcher.group(1);
    }
}
