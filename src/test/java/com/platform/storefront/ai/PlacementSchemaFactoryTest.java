package com.platform.storefront.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.core.JsonValue;
import com.fasterxml.jackson.core.type.TypeReference;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PlacementSchemaFactoryTest {

    private final PlacementSchemaFactory factory = new PlacementSchemaFactory();

    @Test
    void create_shouldOfferExistingAndNewBranches_whenTreeHasFolders() {
        var branches = branchesOf(AiTestFixtures.nestedTree());

        assertThat(branches).hasSize(2);
        assertThat(properties(branches.get(0)).keySet())
                .containsExactlyInAnyOrder("storefrontName", "description", "directoryId");
        assertThat(properties(branches.get(1)).keySet())
                .containsExactlyInAnyOrder("storefrontName", "description", "parentDirectoryId", "newFolderPath");
    }

    @Test
    void create_shouldRestrictDirectoryIdToCallIds_whenTreeHasFolders() {
        var existing = branchesOf(AiTestFixtures.nestedTree()).getFirst();

        var directoryId = property(existing, "directoryId");
        assertThat(directoryId).containsEntry("type", "string");
        assertThat(directoryId.get("enum")).isEqualTo(List.of("1", "2", "3"));
    }

    @Test
    void create_shouldAllowZeroAsParent_whenNewBranchBuilt() {
        var newFolder = branchesOf(AiTestFixtures.nestedTree()).getLast();

        assertThat(property(newFolder, "parentDirectoryId").get("enum")).isEqualTo(List.of("0", "1", "2", "3"));
        assertThat(property(newFolder, "newFolderPath")).containsEntry("type", "string").doesNotContainKey("enum");
    }

    @Test
    void create_shouldOfferOnlyNewBranch_whenTreeIsEmpty() {
        var branches = branchesOf(AiTestFixtures.emptyTree());

        assertThat(branches).hasSize(1);
        assertThat(properties(branches.getFirst())).containsKey("newFolderPath");
        assertThat(property(branches.getFirst(), "parentDirectoryId").get("enum")).isEqualTo(List.of("0"));
    }

    @Test
    void create_shouldRequireEveryPropertyAndForbidOthers_whenBranchesBuilt() {
        for (var branch : branchesOf(AiTestFixtures.nestedTree())) {
            assertThat(branch).containsEntry("type", "object").containsEntry("additionalProperties", false);
            assertThat(asStrings(branch.get("required")))
                    .containsExactlyInAnyOrderElementsOf(properties(branch).keySet());
        }
    }

    @Test
    void create_shouldPutOnlyAnyOfAtRoot_whenSchemaBuilt() {
        var root = factory.create(AiTestFixtures.nestedTree()).schema()._additionalProperties();

        assertThat(root).containsOnlyKeys("anyOf");
    }

    private List<Map<String, Object>> branchesOf(NumberedTree numbering) {
        var root = factory.create(numbering).schema()._additionalProperties();
        return root.get("anyOf").convert(new TypeReference<List<Map<String, Object>>>() {});
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> properties(Map<String, Object> branch) {
        return (Map<String, Object>) branch.get("properties");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> property(Map<String, Object> branch, String name) {
        return (Map<String, Object>) properties(branch).get(name);
    }

    private static List<String> asStrings(Object value) {
        return JsonValue.from(value).convert(new TypeReference<List<String>>() {});
    }
}
