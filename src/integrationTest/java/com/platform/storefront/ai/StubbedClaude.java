package com.platform.storefront.ai;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Message;
import com.anthropic.services.blocking.MessageService;
import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.service.catalog.ProductPlacementAdvisor;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationContext;

public final class StubbedClaude {

    private static final String NEW_FOLDER_ANSWER = "{\"storefrontName\":\"Traced product\","
            + "\"description\":\"Traced description.\",\"parentDirectoryId\":\"0\",\"newFolderPath\":\"%s\"}";

    private StubbedClaude() {}

    public static ProductPlacementAdvisor advisor(ApplicationContext context) {
        return new ClaudeProductPlacementAdvisor(
                context.getBeanProvider(MessageService.class),
                context.getBean(AiProperties.class),
                context.getBean(PlacementPromptBuilder.class),
                context.getBean(PlacementSchemaFactory.class),
                context.getBean(PlacementAnswerValidator.class),
                context.getBean("claudeCircuitBreaker", CircuitBreaker.class),
                context.getBean("claudeBulkhead", Bulkhead.class),
                context.getBean("claudeRetry", Retry.class));
    }

    public static Message newFolderAnswer(AiProperties properties, String folderName) {
        var textBlock = Map.of("type", "text", "text", NEW_FOLDER_ANSWER.formatted(folderName), "citations",
                List.of());
        return JsonValue.from(Map.of(
                "id", "msg_traced",
                "type", "message",
                "role", "assistant",
                "model", properties.model(),
                "content", List.of(textBlock),
                "stop_reason", "end_turn",
                "usage", Map.of("input_tokens", 10, "output_tokens", 5)))
                .convert(Message.class);
    }
}
