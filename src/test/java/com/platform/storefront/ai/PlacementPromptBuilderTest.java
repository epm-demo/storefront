package com.platform.storefront.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.genai.types.Content;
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

        assertThat(lastUserText(call.contents()))
                .contains("1: Beverages\n2: Beverages > Juices\n3: Snacks");
        assertThat(call.numbering().folderIdOf(2)).contains("id-bev-juice");
    }

    @Test
    void build_shouldPutExamplesBeforeUserTurn_whenExamplesConfigured() {
        var properties = AiTestFixtures.properties(List.of(
                new Example("first in", "first out"), new Example("second in", "second out")));
        var request = new PlacementRequest("Juice", "Drinks", NESTED_FOLDERS);

        var call = new PlacementPromptBuilder(properties).build(request);

        assertThat(call.contents()).extracting(Content::role)
                .extracting(role -> role.orElseThrow())
                .containsExactly("user", "model", "user", "model", "user");
        assertThat(call.contents()).extracting(PlacementPromptBuilderTest::text)
                .startsWith("first in", "first out", "second in", "second out");
        assertThat(lastUserText(call.contents())).contains("Name: Juice").contains("Category: Drinks");
    }

    @Test
    void build_shouldEscapePlaceholders_whenProductNameContainsBraces() {
        var request = new PlacementRequest("Sauce {folderTree} $1 {categoryName}", "Cat {productName}", NESTED_FOLDERS);

        var call = builder.build(request);

        var userText = lastUserText(call.contents());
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

        assertThat(lastUserText(call.contents())).endsWith("Folders:\n" + PlacementPromptBuilder.EMPTY_TREE_MARKER);
        assertThat(call.numbering().isEmpty()).isTrue();
    }

    @Test
    void build_shouldNotRenderPricesOrUnits_whenRequestBuilt() {
        var request = new PlacementRequest("Juice", "Drinks", NESTED_FOLDERS);

        var call = builder.build(request);

        assertThat(lastUserText(call.contents()))
                .isEqualTo("Name: Juice\nCategory: Drinks\nFolders:\n1: Beverages\n2: Beverages > Juices\n3: Snacks");
    }

    @Test
    void build_shouldUseConfiguredSystemInstruction_whenCalled() {
        var request = new PlacementRequest("Juice", "Drinks", List.of());

        var call = builder.build(request);

        assertThat(text(call.systemInstruction())).isEqualTo(AiTestFixtures.SYSTEM_PROMPT);
    }

    private static String lastUserText(List<Content> contents) {
        return text(contents.getLast());
    }

    private static String text(Content content) {
        return content.parts().orElseThrow().getFirst().text().orElseThrow();
    }
}
