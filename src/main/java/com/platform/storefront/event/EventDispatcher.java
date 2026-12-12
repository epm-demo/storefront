package com.platform.storefront.event;

import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toMap;

import com.platform.storefront.service.payload.EventEnvelope;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class EventDispatcher {

    private static final int SUPPORTED_VERSION = 1;
    private static final TypeReference<EventEnvelope<JsonNode>> ENVELOPE_TYPE = new TypeReference<>() {};

    private final JsonMapper jsonMapper;
    private final Validator validator;
    private final Map<String, EventHandler<?>> handlersByType;

    EventDispatcher(JsonMapper jsonMapper, Validator validator, List<EventHandler<?>> handlers) {
        this.jsonMapper = jsonMapper;
        this.validator = validator;
        this.handlersByType = handlers.stream().collect(toMap(EventHandler::eventType, Function.identity()));
    }

    public void dispatch(String messageBody) {
        var envelope = readEnvelope(messageBody);
        deliver(handlerFor(envelope), payloadOf(envelope));
    }

    private EventEnvelope<JsonNode> readEnvelope(String messageBody) {
        try {
            return jsonMapper.readValue(messageBody, ENVELOPE_TYPE);
        } catch (JacksonException e) {
            throw new UnprocessableEventException("Message body is not a valid event envelope", e);
        }
    }

    private EventHandler<?> handlerFor(EventEnvelope<JsonNode> envelope) {
        if (envelope.version() != SUPPORTED_VERSION) {
            throw new UnprocessableEventException("Unsupported event version");
        }
        return Optional.ofNullable(envelope.eventType())
                .map(handlersByType::get)
                .orElseThrow(() -> new UnprocessableEventException("Unknown event type"));
    }

    private static JsonNode payloadOf(EventEnvelope<JsonNode> envelope) {
        var payload = envelope.payload();
        if (payload == null || payload.isNull() || payload.isMissingNode()) {
            throw new UnprocessableEventException("Event has no payload");
        }
        return payload;
    }

    private <T> void deliver(EventHandler<T> handler, JsonNode payload) {
        handler.handle(validated(handler.eventType(), toPayload(handler, payload)));
    }

    private <T> T toPayload(EventHandler<T> handler, JsonNode payload) {
        try {
            return jsonMapper.treeToValue(payload, handler.payloadType());
        } catch (JacksonException e) {
            throw new UnprocessableEventException(
                    "%s payload does not match the contract".formatted(handler.eventType()), e);
        }
    }

    private <T> T validated(String eventType, T payload) {
        var violations = validator.validate(payload);
        if (!violations.isEmpty()) {
            throw new UnprocessableEventException("Invalid %s payload: %s".formatted(eventType, describe(violations)));
        }
        return payload;
    }

    private static <T> String describe(Set<ConstraintViolation<T>> violations) {
        return violations.stream()
                .map(violation -> violation.getPropertyPath() + " " + violation.getMessage())
                .sorted()
                .collect(joining(", "));
    }
}
