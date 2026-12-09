package com.platform.storefront.service.payload;

import java.time.Instant;
import java.util.UUID;

public record EventEnvelope<T>(UUID eventId, String eventType, int version, Instant occurredAt, T payload) {}
