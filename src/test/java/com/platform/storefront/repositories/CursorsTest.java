package com.platform.storefront.repositories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.storefront.service.exceptions.InvalidCursorException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

class CursorsTest {

    private static final String CLIENT_ATTRIBUTE = "clientId";
    private static final Set<String> ORDER_KEY = Set.of(CLIENT_ATTRIBUTE, "orderId");
    private static final String CLIENT_ID = "client-1";
    private static final Map<String, AttributeValue> LAST_KEY = Map.of(
            CLIENT_ATTRIBUTE, AttributeValue.fromS(CLIENT_ID),
            "orderId", AttributeValue.fromS("order-7"));

    @Test
    void encode_shouldReturnEmpty_whenLastKeyAbsent() {
        Map<String, AttributeValue> absentKey = Map.of();
        var cursor = Cursors.encode(absentKey);

        assertThat(cursor).isEmpty();
    }

    @Test
    void encode_shouldReturnUrlSafeUnpaddedText_whenLastKeyPresent() {
        var cursor = Cursors.encode(LAST_KEY);

        assertThat(cursor).hasValueSatisfying(value -> assertThat(value).matches("[A-Za-z0-9_-]+"));
    }

    @Test
    void decode_shouldReturnOriginalKey_whenCursorEncodedFromIt() {
        var cursor = Cursors.encode(LAST_KEY).orElseThrow();

        var key = Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID);

        assertThat(key).isEqualTo(LAST_KEY);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenPartitionValueBelongsToOtherCaller() {
        var cursor = Cursors.encode(LAST_KEY).orElseThrow();

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, "client-2"))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenKeyAttributesDiffer() {
        var cursor = encodeJson("{\"clientId\":\"client-1\",\"productId\":\"p-1\"}");

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenKeyHasExtraAttribute() {
        var cursor = encodeJson("{\"clientId\":\"client-1\",\"orderId\":\"o-1\",\"status\":\"PENDING\"}");

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenAttributeValueNull() {
        var cursor = encodeJson("{\"clientId\":\"client-1\",\"orderId\":null}");

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenNotBase64() {
        assertThatThrownBy(() -> Cursors.decode("not base64!", ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenPayloadNotJson() {
        var cursor = encodeJson("clientId=client-1");

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenPayloadJsonNull() {
        var cursor = encodeJson("null");

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenPayloadNotObject() {
        var cursor = encodeJson("[\"client-1\",\"order-7\"]");

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenValueNotText() {
        var cursor = encodeJson("{\"clientId\":\"client-1\",\"orderId\":{\"S\":\"order-7\"}}");

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    void decode_shouldThrowInvalidCursor_whenCursorBlank(String cursor) {
        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void decode_shouldThrowInvalidCursor_whenKeyValueBlank(String blank) {
        var cursor = encodeJson("{\"clientId\":\"client-1\",\"orderId\":\"" + blank + "\"}");

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenKeyValueExceeds1024Bytes() {
        var cursor = encodeJson(orderKeyJson("a".repeat(1025)));

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldThrowInvalidCursor_whenMultiByteKeyValueExceeds1024Bytes() {
        var cursor = encodeJson(orderKeyJson("\u00e9".repeat(513)));

        assertThatThrownBy(() -> Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decode_shouldReturnKey_whenKeyValueIsExactly1024Bytes() {
        var value = "a".repeat(1024);
        var cursor = encodeJson(orderKeyJson(value));

        var key = Cursors.decode(cursor, ORDER_KEY, CLIENT_ATTRIBUTE, CLIENT_ID);

        assertThat(key).containsEntry("orderId", AttributeValue.fromS(value));
    }

    private static String orderKeyJson(String orderId) {
        return "{\"clientId\":\"client-1\",\"orderId\":\"" + orderId + "\"}";
    }

    private static String encodeJson(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}
