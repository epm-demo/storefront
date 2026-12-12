package com.platform.storefront.api;

import static com.platform.storefront.support.ItemFixtures.newClient;
import static com.platform.storefront.support.SupplierEvents.DEFAULT_PRICE_TYPE_ID;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.event.outbox.OutboxPublishScheduler;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import com.platform.storefront.support.MessageBus;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class ReportRequestIT extends IntegrationTest {

    private static final String REPORT_TYPE = "sales-by-product";
    private static final String FROM = "2026-11-01";
    private static final String TO = "2026-11-30";

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private OutboxPublishScheduler outboxPublishScheduler;

    private ClientItem client;

    @BeforeEach
    void setUp() {
        client = newClient(DEFAULT_PRICE_TYPE_ID);
        clientRepository.save(client);
    }

    @Test
    void requestReport_shouldAnswer202AndPublishReportRequested_whenRequestValid() {
        var result = requestReport(FROM, TO);
        var requestId = body(result).get("requestId").asString();

        outboxPublishScheduler.publishPendingEvents();

        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
        var messages = awaitMessages(MessageBus.REPORT_QUEUE);
        assertThat(messages).singleElement()
                .satisfies(message -> assertThat(
                        message.messageAttributes().get(MessageBus.EVENT_TYPE_ATTRIBUTE).stringValue())
                        .isEqualTo("ReportRequested"));
        var envelope = json(messages.getFirst().body());
        assertThat(envelope.get("eventType").asString()).isEqualTo("ReportRequested");
        assertThat(envelope.get("payload")).isEqualTo(jsonMapper.valueToTree(Map.of(
                "requestId", requestId,
                "clientId", client.getClientId(),
                "reportType", REPORT_TYPE,
                "from", FROM,
                "to", TO)));
    }

    @Test
    void requestReport_shouldAnswer202_whenPeriodIsOneDay() {
        var result = requestReport(FROM, FROM);

        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
    }

    @Test
    void requestReport_shouldAnswer400_whenFromAfterTo() {
        var result = requestReport(TO, FROM);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void requestReport_shouldWriteNoOutboxItem_whenFromAfterTo() {
        requestReport(TO, FROM);

        assertThat(tables.items(DynamoDbTables.OUTBOX)).isEmpty();
    }

    @Test
    void requestReport_shouldAnswer400_whenReportTypeUnknown() {
        var result = post(asClient(client), Map.of("reportType", "stock-levels", "from", FROM, "to", TO),
                "/reports");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(body(result).get("detail").asString())
                .isEqualTo("The request body is malformed or contains an invalid value.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-11-01T10:00:00", "2026-11-01T10:00:00Z"})
    void requestReport_shouldAnswer400Problem_whenFromIsDateTime(String dateTime) {
        var result = requestReport(dateTime, TO);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result.getResponse().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(body(result).get("detail").asString())
                .isEqualTo("The request body is malformed or contains an invalid value.");
        assertThat(tables.items(DynamoDbTables.OUTBOX)).isEmpty();
    }

    @Test
    void requestReport_shouldAnswer400_whenToIsDateTime() {
        var result = requestReport(FROM, "2026-11-30T00:00:00");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private MvcTestResult requestReport(String from, String to) {
        return post(asClient(client), Map.of("reportType", REPORT_TYPE, "from", from, "to", to), "/reports");
    }
}
