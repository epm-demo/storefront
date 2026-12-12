package com.platform.storefront.service.report;

import com.platform.storefront.dto.ReportRequestDto;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.OutboxRepository;
import com.platform.storefront.service.client.CallerResolver;
import com.platform.storefront.service.exceptions.InvalidRequestException;
import com.platform.storefront.service.outbox.OutboxWriter;
import com.platform.storefront.service.payload.ReportRequestedPayload;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private final CallerResolver callerResolver;
    private final OutboxWriter outboxWriter;
    private final OutboxRepository outboxRepository;

    public UUID request(ReportRequestDto request) {
        if (request.getFrom().isAfter(request.getTo())) {
            throw InvalidRequestException.invalidReportPeriod(request.getFrom().toString(),
                    request.getTo().toString());
        }
        var clientId = UUID.fromString(callerResolver.currentClient().getClientId());
        var requestId = UUID.randomUUID();
        var payload = new ReportRequestedPayload(requestId, clientId, request.getReportType().getValue(),
                request.getFrom(), request.getTo());
        outboxRepository.save(outboxWriter.envelope(ReportRequestedPayload.EVENT_TYPE, payload));
        log.atInfo()
                .addKeyValue("event", LogEvent.REPORT_REQUESTED)
                .addKeyValue("clientId", clientId)
                .addKeyValue("requestId", requestId)
                .log("Report requested");
        return requestId;
    }
}
