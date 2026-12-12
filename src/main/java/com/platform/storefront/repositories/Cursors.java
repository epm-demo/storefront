package com.platform.storefront.repositories;

import com.platform.storefront.service.exceptions.InvalidCursorException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

final class Cursors {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, String>> KEY_TYPE = new TypeReference<>() {};

    private static final int MAX_KEY_VALUE_BYTES = 1024;

    private Cursors() {}

    static Optional<String> encode(Map<String, AttributeValue> lastEvaluatedKey) {
        return Optional.ofNullable(lastEvaluatedKey)
                .filter(key -> !key.isEmpty())
                .map(Cursors::toJson)
                .map(json -> Base64.getUrlEncoder().withoutPadding().encodeToString(json));
    }

    static Map<String, AttributeValue> decode(String cursor, Set<String> keyAttributes, String partitionAttribute,
            String partitionValue) {
        var key = readKey(cursor);
        if (!key.keySet().equals(keyAttributes) || !key.values().stream().allMatch(Cursors::isValidKeyValue)
                || !partitionValue.equals(key.get(partitionAttribute))) {
            throw new InvalidCursorException();
        }
        return key.entrySet()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> AttributeValue.fromS(entry.getValue())));
    }

    private static boolean isValidKeyValue(String value) {
        return value != null && !value.isBlank()
                && value.getBytes(StandardCharsets.UTF_8).length <= MAX_KEY_VALUE_BYTES;
    }

    private static byte[] toJson(Map<String, AttributeValue> key) {
        var stringKey = key.entrySet()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().s()));
        return JSON.writeValueAsString(stringKey).getBytes(StandardCharsets.UTF_8);
    }

    private static Map<String, String> readKey(String cursor) {
        try {
            var json = Base64.getUrlDecoder().decode(cursor);
            return Optional.ofNullable(JSON.readValue(json, KEY_TYPE)).orElseThrow(InvalidCursorException::new);
        } catch (IllegalArgumentException | JacksonException e) {
            throw new InvalidCursorException();
        }
    }
}
