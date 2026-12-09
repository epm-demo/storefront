package com.platform.storefront.ai;

import com.google.genai.types.Content;
import com.google.genai.types.Part;
import com.platform.storefront.config.ai.AiProperties;
import com.platform.storefront.service.catalog.PlacementRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PlacementPromptBuilder {

    static final String EMPTY_TREE_MARKER = "(no folders yet)";

    private static final String USER_ROLE = "user";
    private static final String MODEL_ROLE = "model";
    private static final String PRODUCT_NAME = "productName";
    private static final String CATEGORY_NAME = "categoryName";
    private static final String FOLDER_TREE = "folderTree";
    private static final Pattern PLACEHOLDER = Pattern
            .compile("\\{(" + PRODUCT_NAME + "|" + CATEGORY_NAME + "|" + FOLDER_TREE + ")}");

    private final AiProperties properties;

    PromptedCall build(PlacementRequest request) {
        var numbering = new NumberedTree(request.folders());
        var contents = new ArrayList<>(exampleTurns());
        contents.add(turn(USER_ROLE, userText(request, numbering)));
        var systemInstruction = Content.fromParts(Part.fromText(properties.prompt().system()));
        return new PromptedCall(List.copyOf(contents), systemInstruction, numbering);
    }

    private List<Content> exampleTurns() {
        return properties.prompt()
                .examples()
                .stream()
                .flatMap(example -> Stream.of(turn(USER_ROLE, example.input()), turn(MODEL_ROLE, example.output())))
                .toList();
    }

    private String userText(PlacementRequest request, NumberedTree numbering) {
        var values = Map.of(
                PRODUCT_NAME, withoutBraces(request.productName()),
                CATEGORY_NAME, withoutBraces(request.categoryName()),
                FOLDER_TREE, renderTree(numbering));
        return PLACEHOLDER
                .matcher(properties.prompt().userTemplate())
                .replaceAll(placeholder -> Matcher.quoteReplacement(values.get(placeholder.group(1))));
    }

    private static String renderTree(NumberedTree numbering) {
        if (numbering.isEmpty()) {
            return EMPTY_TREE_MARKER;
        }
        var ids = numbering.ids();
        var folders = numbering.folders();
        return IntStream.range(0, folders.size())
                .mapToObj(index -> ids.get(index) + ": " + folders.get(index).path())
                .collect(Collectors.joining("\n"));
    }

    private static String withoutBraces(String productValue) {
        return productValue.replace('{', '(').replace('}', ')');
    }

    private static Content turn(String role, String text) {
        return Content.builder().role(role).parts(Part.fromText(text)).build();
    }
}
