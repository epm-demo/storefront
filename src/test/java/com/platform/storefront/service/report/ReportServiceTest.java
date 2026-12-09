package com.platform.storefront.service.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.dto.ReportRequestDto;
import com.platform.storefront.repositories.OutboxRepository;
import com.platform.storefront.service.client.CallerResolver;
import com.platform.storefront.service.exceptions.InvalidRequestException;
import com.platform.storefront.service.exceptions.UnknownCallerException;
import com.platform.storefront.service.outbox.OutboxWriter;
import com.platform.storefront.service.payload.ReportRequestedPayload;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    private static final String CLIENT_ID = "3b2f6c1e-8d4a-4e7b-9c05-1a6e2d8f4b37";
    private static final LocalDate FROM = LocalDate.of(2026, 1, 1);
    private static final LocalDate TO = LocalDate.of(2026, 1, 31);

    @Mock
    private CallerResolver callerResolver;

    @Mock
    private OutboxWriter outboxWriter;

    @Mock
    private OutboxRepository outboxRepository;

    @InjectMocks
    private ReportService reportService;

    @Test
    void request_shouldSaveReportRequestedWithPayloadFields_whenPeriodValid() {
        givenClient();
        var item = new OutboxItem("out-1", ReportRequestedPayload.EVENT_TYPE, "{}", Instant.EPOCH);
        var payload = ArgumentCaptor.forClass(Object.class);
        when(outboxWriter.envelope(org.mockito.ArgumentMatchers.eq(ReportRequestedPayload.EVENT_TYPE),
                payload.capture())).thenReturn(item);

        var requestId = reportService.request(report(FROM, TO));

        verify(outboxRepository).save(item);
        assertThat(payload.getValue()).isEqualTo(new ReportRequestedPayload(requestId, UUID.fromString(CLIENT_ID),
                "sales-by-product", FROM, TO));
    }

    @Test
    void request_shouldAcceptSingleDayPeriod_whenFromEqualsTo() {
        givenClient();
        when(outboxWriter.envelope(any(), any())).thenReturn(new OutboxItem());

        assertThat(reportService.request(report(FROM, FROM))).isNotNull();
        verify(outboxRepository).save(any());
    }

    @Test
    void request_shouldThrowInvalidRequest_whenFromAfterTo() {
        assertThatThrownBy(() -> reportService.request(report(TO, FROM)))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("code")
                .isEqualTo("error.bad-request.report-period");
        verify(outboxRepository, never()).save(any());
    }

    @Test
    void request_shouldThrowUnknownCaller_whenCallerNotRegistered() {
        when(callerResolver.currentClient()).thenThrow(new UnknownCallerException());

        assertThatThrownBy(() -> reportService.request(report(FROM, TO)))
                .isInstanceOf(UnknownCallerException.class);
        verify(outboxRepository, never()).save(any());
    }

    private void givenClient() {
        var client = new ClientItem();
        client.setClientId(CLIENT_ID);
        when(callerResolver.currentClient()).thenReturn(client);
    }

    private static ReportRequestDto report(LocalDate from, LocalDate to) {
        return new ReportRequestDto(ReportRequestDto.ReportTypeEnum.SALES_BY_PRODUCT, from, to);
    }
}
