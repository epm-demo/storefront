package com.platform.storefront.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.service.catalog.Placement.ExistingFolderPlacement;
import com.platform.storefront.service.catalog.Placement.NewFolderPlacement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlacementAnswerValidatorTest {

    private static final String NAMING = "\"storefrontName\":\"Orange juice\",\"description\":\"A juice.\"";

    private final PlacementAnswerValidator validator = new PlacementAnswerValidator();
    private final NumberedTree tree = AiTestFixtures.nestedTree();

    @Test
    void validate_shouldReturnExistingFolder_whenDirectoryIdKnown() {
        var placement = validator.validate("{" + NAMING + ",\"directoryId\":\"2\"}", tree);

        assertThat(placement).isEqualTo(new ExistingFolderPlacement("Orange juice", "A juice.", "id-bev-juice"));
    }

    @Test
    void validate_shouldReturnNewFolderUnderParent_whenParentIdKnown() {
        var answer = "{" + NAMING + ",\"parentDirectoryId\":\"3\",\"newFolderPath\":\" Chips > Spicy \"}";

        var placement = validator.validate(answer, tree);

        assertThat(placement)
                .isEqualTo(new NewFolderPlacement("Orange juice", "A juice.", "id-snacks", List.of("Chips", "Spicy")));
    }

    @Test
    void validate_shouldReturnTopLevelChain_whenParentIdIsZero() {
        var answer = "{" + NAMING + ",\"parentDirectoryId\":\"0\",\"newFolderPath\":\"Stationery\"}";

        var placement = validator.validate(answer, tree);

        assertThat(placement)
                .isEqualTo(new NewFolderPlacement("Orange juice", "A juice.", Folders.ROOT_ID, List.of("Stationery")));
    }

    @Test
    void validate_shouldReturnTopLevelChain_whenTreeIsEmptyAndParentIdIsZero() {
        var answer = "{" + NAMING + ",\"parentDirectoryId\":\"0\",\"newFolderPath\":\"A\"}";

        var placement = validator.validate(answer, AiTestFixtures.emptyTree());

        assertThat(placement).isInstanceOf(NewFolderPlacement.class);
    }

    @Test
    void validate_shouldThrow_whenDirectoryIdUnknown() {
        assertRejected("{" + NAMING + ",\"directoryId\":\"4\"}");
    }

    @Test
    void validate_shouldThrow_whenDirectoryIdIsZero() {
        assertRejected("{" + NAMING + ",\"directoryId\":\"0\"}");
    }

    @Test
    void validate_shouldThrow_whenDirectoryIdIsNotANumber() {
        assertRejected("{" + NAMING + ",\"directoryId\":\"abc\"}");
    }

    @Test
    void validate_shouldThrow_whenDirectoryIdIsNotAString() {
        assertRejected("{" + NAMING + ",\"directoryId\":1}");
    }

    @Test
    void validate_shouldThrow_whenParentIdUnknown() {
        assertRejected("{" + NAMING + ",\"parentDirectoryId\":\"9\",\"newFolderPath\":\"A\"}");
    }

    @Test
    void validate_shouldThrow_whenParentIdIsNegative() {
        assertRejected("{" + NAMING + ",\"parentDirectoryId\":\"-1\",\"newFolderPath\":\"A\"}");
    }

    @Test
    void validate_shouldAcceptPath_whenExactlyEightSegments() {
        var placement = validator.validate(newFolderAnswer("1>2>3>4>5>6>7>8"), tree);

        assertThat(((NewFolderPlacement) placement).segments()).hasSize(8);
    }

    @Test
    void validate_shouldThrow_whenPathHasMoreThanEightSegments() {
        assertRejected(newFolderAnswer("1>2>3>4>5>6>7>8>9"));
    }

    @Test
    void validate_shouldThrow_whenPathContainsLineBreak() {
        assertRejected(newFolderAnswer("A\\nB"));
    }

    @Test
    void validate_shouldThrow_whenPathContainsCarriageReturn() {
        assertRejected(newFolderAnswer("A\\rB"));
    }

    @Test
    void validate_shouldAcceptSegment_whenExactly255Characters() {
        var placement = validator.validate(newFolderAnswer("x".repeat(255)), tree);

        assertThat(((NewFolderPlacement) placement).segments().getFirst()).hasSize(255);
    }

    @Test
    void validate_shouldThrow_whenSegmentLongerThan255Characters() {
        assertRejected(newFolderAnswer("x".repeat(256)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "A>", ">A", "A> >B"})
    void validate_shouldThrow_whenPathHasEmptySegment(String path) {
        assertRejected(newFolderAnswer(path));
    }

    @Test
    void validate_shouldThrow_whenAnswerMatchesNeitherShape() {
        assertRejected("{" + NAMING + "}");
    }

    @Test
    void validate_shouldThrow_whenAnswerMixesBothShapes() {
        assertRejected("{" + NAMING + ",\"directoryId\":\"1\",\"parentDirectoryId\":\"1\",\"newFolderPath\":\"A\"}");
    }

    @Test
    void validate_shouldThrow_whenNewFolderPathMissingParent() {
        assertRejected("{" + NAMING + ",\"newFolderPath\":\"A\"}");
    }

    @Test
    void validate_shouldThrow_whenAnswerIsNotJson() {
        assertRejected("not json at all");
    }

    @Test
    void validate_shouldThrow_whenAnswerIsNotAnObject() {
        assertRejected("[1,2]");
    }

    @Test
    void validate_shouldThrow_whenAnswerIsEmptyText() {
        assertRejected("");
    }

    @Test
    void validate_shouldThrow_whenNameIsBlank() {
        assertRejected("{\"storefrontName\":\"  \",\"description\":\"D\",\"directoryId\":\"1\"}");
    }

    @Test
    void validate_shouldThrow_whenDescriptionIsMissing() {
        assertRejected("{\"storefrontName\":\"N\",\"directoryId\":\"1\"}");
    }

    @Test
    void validate_shouldThrow_whenNameContainsLineBreak() {
        assertRejected("{\"storefrontName\":\"A\\nB\",\"description\":\"D\",\"directoryId\":\"1\"}");
    }

    @Test
    void validate_shouldThrow_whenDescriptionContainsLineBreak() {
        assertRejected("{\"storefrontName\":\"N\",\"description\":\"A\\r\\nB\",\"directoryId\":\"1\"}");
    }

    @Test
    void validate_shouldAcceptName_whenExactly100Characters() {
        var answer = "{\"storefrontName\":\"" + "n".repeat(100) + "\",\"description\":\"D\",\"directoryId\":\"1\"}";

        assertThat(validator.validate(answer, tree).storefrontName()).hasSize(100);
    }

    @Test
    void validate_shouldThrow_whenNameLongerThan100Characters() {
        assertRejected("{\"storefrontName\":\"" + "n".repeat(101) + "\",\"description\":\"D\",\"directoryId\":\"1\"}");
    }

    @Test
    void validate_shouldAcceptDescription_whenExactly300Characters() {
        var answer = "{\"storefrontName\":\"N\",\"description\":\"" + "d".repeat(300) + "\",\"directoryId\":\"1\"}";

        assertThat(validator.validate(answer, tree).description()).hasSize(300);
    }

    @Test
    void validate_shouldThrow_whenDescriptionLongerThan300Characters() {
        assertRejected("{\"storefrontName\":\"N\",\"description\":\"" + "d".repeat(301) + "\",\"directoryId\":\"1\"}");
    }

    private String newFolderAnswer(String path) {
        return "{" + NAMING + ",\"parentDirectoryId\":\"1\",\"newFolderPath\":\"" + path + "\"}";
    }

    private void assertRejected(String answer) {
        assertThatThrownBy(() -> validator.validate(answer, tree)).isInstanceOf(InvalidPlacementAnswerException.class);
    }
}
