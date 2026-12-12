package com.platform.storefront.ai;

import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.GatewayTimeoutException;
import com.anthropic.errors.InternalServerException;
import com.anthropic.errors.NotFoundException;
import com.anthropic.errors.OverloadedException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.RequestTimeoutException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.messages.Message;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ClaudeMessages {

    static final String END_TURN = "end_turn";
    static final String REFUSAL = "refusal";
    static final String MAX_TOKENS = "max_tokens";

    private ClaudeMessages() {}

    static Message answer(String text) {
        return message(END_TURN, List.of(textBlock(text)));
    }

    static Message thoughtThenAnswer(String text) {
        return message(END_TURN, List.of(thinkingBlock(), textBlock(text)));
    }

    static Message stoppedWith(String stopReason) {
        return message(stopReason, List.of(thinkingBlock()));
    }

    static Message emptyAnswer() {
        return message(END_TURN, List.of());
    }

    static AnthropicServiceException apiError(int status, String secretDetail) {
        var headers = Headers.builder().build();
        return switch (status) {
            case 400 -> BadRequestException.builder()
                    .headers(headers)
                    .body(errorBody("invalid_request_error", secretDetail))
                    .build();
            case 401 -> UnauthorizedException.builder()
                    .headers(headers)
                    .body(errorBody("authentication_error", secretDetail))
                    .build();
            case 403 -> PermissionDeniedException.builder()
                    .headers(headers)
                    .body(errorBody("permission_error", secretDetail))
                    .build();
            case 404 ->
                NotFoundException.builder().headers(headers).body(errorBody("not_found_error", secretDetail)).build();
            case 408 -> RequestTimeoutException.builder()
                    .headers(headers)
                    .body(errorBody("timeout_error", secretDetail))
                    .build();
            case 429 ->
                RateLimitException.builder().headers(headers).body(errorBody("rate_limit_error", secretDetail)).build();
            case 504 -> GatewayTimeoutException.builder()
                    .statusCode(status)
                    .headers(headers)
                    .body(errorBody("timeout_error", secretDetail))
                    .build();
            case 529 -> OverloadedException.builder()
                    .statusCode(status)
                    .headers(headers)
                    .body(errorBody("overloaded_error", secretDetail))
                    .build();
            default -> InternalServerException.builder()
                    .statusCode(status)
                    .headers(headers)
                    .body(errorBody("api_error", secretDetail))
                    .build();
        };
    }

    static String errorTypeOf(int status) {
        return apiError(status, "").type().orElseThrow().asString();
    }

    private static JsonValue errorBody(String type, String detail) {
        return JsonValue.from(Map.of("type", "error", "error", Map.of("type", type, "message", "rejected: " + detail)));
    }

    private static Message message(String stopReason, List<Map<String, Object>> content) {
        var message = new LinkedHashMap<String, Object>();
        message.put("id", "msg_test");
        message.put("type", "message");
        message.put("role", "assistant");
        message.put("model", AiTestFixtures.MODEL);
        message.put("content", new ArrayList<>(content));
        message.put("stop_reason", stopReason);
        message.put("stop_sequence", null);
        message.put("usage", Map.of("input_tokens", 10, "output_tokens", 5));
        return JsonValue.from(message).convert(Message.class);
    }

    private static Map<String, Object> textBlock(String text) {
        var block = new LinkedHashMap<String, Object>();
        block.put("type", "text");
        block.put("text", text);
        block.put("citations", null);
        return block;
    }

    private static Map<String, Object> thinkingBlock() {
        return Map.of("type", "thinking", "thinking", "", "signature", "signature-test");
    }
}
