package com.platform.storefront.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.genai.types.Schema;
import com.google.genai.types.Type;
import org.junit.jupiter.api.Test;

class PlacementSchemaFactoryTest {

    private final PlacementSchemaFactory factory = new PlacementSchemaFactory();

    @Test
    void create_shouldOfferExistingAndNewBranches_whenTreeHasFolders() {
        var schema = factory.create(AiTestFixtures.nestedTree());

        var branches = schema.anyOf().orElseThrow();
        assertThat(branches).hasSize(2);
        assertThat(branches.get(0).properties().orElseThrow().keySet())
                .containsExactlyInAnyOrder("storefrontName", "description", "directoryId");
        assertThat(branches.get(1).properties().orElseThrow().keySet())
                .containsExactlyInAnyOrder("storefrontName", "description", "parentDirectoryId", "newFolderPath");
    }

    @Test
    void create_shouldRestrictDirectoryIdToCallIds_whenTreeHasFolders() {
        var schema = factory.create(AiTestFixtures.nestedTree());

        var existing = schema.anyOf().orElseThrow().getFirst();
        var directoryId = existing.properties().orElseThrow().get("directoryId");
        assertThat(directoryId.type().orElseThrow().knownEnum()).isEqualTo(Type.Known.STRING);
        assertThat(directoryId.enum_().orElseThrow()).containsExactly("1", "2", "3");
    }

    @Test
    void create_shouldAllowZeroAsParent_whenNewBranchBuilt() {
        var schema = factory.create(AiTestFixtures.nestedTree());

        var newFolder = schema.anyOf().orElseThrow().getLast();
        var parentId = newFolder.properties().orElseThrow().get("parentDirectoryId");
        assertThat(parentId.enum_().orElseThrow()).containsExactly("0", "1", "2", "3");
        assertThat(newFolder.properties().orElseThrow().get("newFolderPath").type().orElseThrow().knownEnum())
                .isEqualTo(Type.Known.STRING);
    }

    @Test
    void create_shouldOfferOnlyNewBranch_whenTreeIsEmpty() {
        var schema = factory.create(AiTestFixtures.emptyTree());

        var branches = schema.anyOf().orElseThrow();
        assertThat(branches).hasSize(1);
        assertThat(branches.getFirst().properties().orElseThrow()).containsKey("newFolderPath");
        assertThat(branches.getFirst().properties().orElseThrow().get("parentDirectoryId").enum_().orElseThrow())
                .containsExactly("0");
    }

    @Test
    void create_shouldRequireEveryProperty_whenBranchesBuilt() {
        var schema = factory.create(AiTestFixtures.nestedTree());

        for (Schema branch : schema.anyOf().orElseThrow()) {
            assertThat(branch.type().orElseThrow().knownEnum()).isEqualTo(Type.Known.OBJECT);
            assertThat(branch.required().orElseThrow())
                    .containsExactlyInAnyOrderElementsOf(branch.properties().orElseThrow().keySet());
        }
    }
}
