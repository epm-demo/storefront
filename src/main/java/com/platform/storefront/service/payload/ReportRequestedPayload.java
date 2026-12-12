package com.platform.storefront.service.payload;

import java.time.LocalDate;
import java.util.UUID;

public record ReportRequestedPayload(UUID requestId, UUID clientId, String reportType, LocalDate from, LocalDate to) {

    public static final String EVENT_TYPE = "ReportRequested";
}
