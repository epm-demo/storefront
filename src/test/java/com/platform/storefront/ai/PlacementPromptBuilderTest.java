package com.platform.storefront.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.models.messages.MessageParam;
import com.platform.storefront.config.ai.AiProperties.Example;
import com.platform.storefront.service.catalog.FolderPath;
import com.platform.storefront.service.catalog.PlacementRequest;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlacementPromptBuilderTest {

    private static final List<FolderPath> NESTED_FOLDERS = List.of(
            new FolderPath("id-bev-juice", "Beverages > Juices"),
            new FolderPath("id-snacks", "Snacks"),
            new FolderPath("id-bev", "Beverages"));

    private final PlacementPromptBuilder builder = new PlacementPromptBuilder(AiTestFixtures.properties());

    @Test
    void build_shouldListFoldersAsNumberedFullPaths_whenTreeIsNested() {
        var request = new PlacementRequest("Juice", "Drinks", NESTED_FOLDERS);

        var call = builder.build(request);

        assertThat(lastUserText(call.messages()))
                .contains("1: Beverages\n2: Beverages > Juices\n3: Snacks");
        assertThat(call.numbering().folderIdOf(2)).contains("id-bev-juice");
    }

    @Test
    void build_shouldPutExamplesBeforeUserTurn_whenExamplesConfigured() {
        var properties = AiTestFixtures.properties(List.of(
                new Example("first in", "first out"), new Example("second in", "second out")));
        var request = new PlacementRequest("Juice", "Drinks", NESTED_FOLDERS);

        var call = new PlacementPromptBuilder(properties).build(request);

        assertThat(call.messages()).extracting(message -> message.role().asString())
                .containsExactly("user", "assistant", "user", "assistant", "user");
        assertThat(call.messages()).extracting(PlacementPromptBuilderTest::text)
                .startsWith("first in", "first out", "second in", "second out");
        assertThat(lastUserText(call.messages())).contains("Name: Juice").contains("Category: Drinks");
    }

    @Test
    void build_shouldEscapePlaceholders_whenProductNameContainsBraces() {
        var request = new PlacementRequest("Sauce {folderTree} $1 {categoryName}", "Cat {productName}", NESTED_FOLDERS);

        var call = builder.build(request);

        var userText = lastUserText(call.messages());
        assertThat(userText)
                .contains("Name: Sauce (folderTree) $1 (categoryName)")
                .contains("Category: Cat (productName)")
                .contains("1: Beverages");
        assertThat(userText).doesNotContain("{").doesNotContain("}");
    }

    @Test
    void build_shouldRenderNoFoldersMarker_whenTreeIsEmpty() {
        var request = new PlacementRequest("Juice", "Drinks", List.of());

        var call = builder.build(request);

        assertThat(lastUserText(call.messages())).endsWith("Folders:\n" + PlacementPromptBuilder.EMPTY_TREE_MARKER);
        assertThat(call.numbering().isEmpty()).isTrue();
    }

    @Test
    void build_shouldNotRenderPricesOrUnits_whenRequestBuilt() {
        var request = new PlacementRequest("Juice", "Drinks", NESTED_FOLDERS);

        var call = builder.build(request);

        assertThat(lastUserText(call.messages()))
                .isEqualTo("Name: Juice\nCategory: Drinks\nFolders:\n1: Beverages\n2: Beverages > Juices\n3: Snacks");
    }

    @Test
    void build_shouldUseConfiguredSystemInstruction_whenCalled() {
        var request = new PlacementRequest("Juice", "Drinks", List.of());

        var call = builder.build(request);

        assertThat(call.systemPrompt()).isEqualTo(AiTestFixtures.SYSTEM_PROMPT);
    }

    private static String lastUserText(List<MessageParam> messages) {
        return text(messages.getLast());
    }

    private static String text(MessageParam message) {
        return message.content().asString();
    }
}
