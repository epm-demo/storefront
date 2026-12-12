package com.platform.storefront.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.config.ai.AiProperties.Thinking;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ThinkingSelectorTest {

    @Test
    void select_shouldDisableThinking_whenThinkingOffForHaiku() {
        var thinking = ThinkingSelector.select("claude-haiku-5-5", Thinking.OFF);

        assertThat(thinking.isDisabled()).isTrue();
    }

    @Test
    void select_shouldSendBetweenTools_whenThinkingOffForSonnet() {
        var thinking = ThinkingSelector.select("claude-sonnet-5-5", Thinking.OFF);

        assertThat(thinking.isBetweenTools()).isTrue();
        assertThat(thinking.isDisabled()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"claude-haiku-5-5", "claude-sonnet-5-5"})
    void select_shouldSendAdaptive_whenThinkingAdaptive(String model) {
        var thinking = ThinkingSelector.select(model, Thinking.ADAPTIVE);

        assertThat(thinking.isAdaptive()).isTrue();
    }
}
