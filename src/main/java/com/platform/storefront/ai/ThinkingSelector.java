package com.platform.storefront.ai;

import com.anthropic.models.messages.ThinkingConfigAdaptive;
import com.anthropic.models.messages.ThinkingConfigBetweenTools;
import com.anthropic.models.messages.ThinkingConfigDisabled;
import com.anthropic.models.messages.ThinkingConfigParam;
import com.platform.storefront.config.ai.AiProperties.Thinking;
import java.util.Set;

final class ThinkingSelector {

    private static final Set<String> MODELS_OFF_ONLY_BETWEEN_TOOLS = Set.of("claude-sonnet-5-5");

    private ThinkingSelector() {}

    static ThinkingConfigParam select(String model, Thinking thinking) {
        return switch (thinking) {
            case ADAPTIVE -> ThinkingConfigParam.ofAdaptive(ThinkingConfigAdaptive.builder().build());
            case OFF -> thinkingOff(model);
        };
    }

    private static ThinkingConfigParam thinkingOff(String model) {
        if (MODELS_OFF_ONLY_BETWEEN_TOOLS.contains(model)) {
            return ThinkingConfigParam.ofBetweenTools(ThinkingConfigBetweenTools.builder().build());
        }
        return ThinkingConfigParam.ofDisabled(ThinkingConfigDisabled.builder().build());
    }
}
