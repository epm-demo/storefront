package com.platform.storefront.ai;

import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.config.ai.AiProperties.Bulkhead;
import com.platform.storefront.config.ai.AiProperties.CircuitBreaker;
import com.platform.storefront.config.ai.AiProperties.Example;
import com.platform.storefront.config.ai.AiProperties.Prompt;
import com.platform.storefront.config.ai.AiProperties.Thinking;
import com.platform.storefront.service.catalog.FolderPath;
import java.time.Duration;
import java.util.List;

final class AiTestFixtures {

    static final String MODEL = "test-model";
    static final Thinking THINKING = Thinking.OFF;
    static final String EFFORT = "low";
    static final long MAX_TOKENS = 1024;
    static final String SYSTEM_PROMPT = "You place products into folders.";
    static final Duration RETRY_WAIT = Duration.ofMillis(5);
    static final String USER_TEMPLATE = "Name: {productName}\nCategory: {categoryName}\nFolders:\n{folderTree}";

    private AiTestFixtures() {}

    static AiProperties properties() {
        return properties(List.of(new Example("example input", "example output")));
    }

    static AiProperties properties(List<Example> examples) {
        return new AiProperties(
                MODEL,
                THINKING,
                EFFORT,
                MAX_TOKENS,
                Duration.ofSeconds(1),
                2,
                RETRY_WAIT,
                new CircuitBreaker(10, 5, 50, Duration.ofSeconds(30), 2),
                new Bulkhead(3, Duration.ofMillis(100)),
                new Prompt(SYSTEM_PROMPT, USER_TEMPLATE, examples));
    }

    static NumberedTree nestedTree() {
        return new NumberedTree(List.of(
                new FolderPath("id-bev-juice", "Beverages > Juices"),
                new FolderPath("id-bev", "Beverages"),
                new FolderPath("id-snacks", "Snacks")));
    }

    static NumberedTree emptyTree() {
        return new NumberedTree(List.of());
    }
}
