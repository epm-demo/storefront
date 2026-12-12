package com.platform.storefront.ai;

import com.anthropic.models.messages.MessageParam;
import java.util.List;

record PromptedCall(List<MessageParam> messages, String systemPrompt, NumberedTree numbering) {}
