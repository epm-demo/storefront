package com.platform.storefront.ai;

import com.google.genai.types.Content;
import java.util.List;

record PromptedCall(List<Content> contents, Content systemInstruction, NumberedTree numbering) {}
