package com.platform.storefront.ai;

import static com.platform.storefront.ai.AnswerFields.DESCRIPTION;
import static com.platform.storefront.ai.AnswerFields.DIRECTORY_ID;
import static com.platform.storefront.ai.AnswerFields.NEW_FOLDER_PATH;
import static com.platform.storefront.ai.AnswerFields.PARENT_DIRECTORY_ID;
import static com.platform.storefront.ai.AnswerFields.ROOT_DIRECTORY_ID;
import static com.platform.storefront.ai.AnswerFields.STOREFRONT_NAME;

import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.service.catalog.Placement;
import com.platform.storefront.service.catalog.Placement.ExistingFolderPlacement;
import com.platform.storefront.service.catalog.Placement.NewFolderPlacement;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class PlacementAnswerValidator {

    static final int MAX_STOREFRONT_NAME_LENGTH = 100;
    static final int MAX_DESCRIPTION_LENGTH = 300;
    static final int MAX_PATH_SEGMENTS = 8;
    static final int MAX_SEGMENT_LENGTH = 255;

    private static final int ROOT_NUMBER = Integer.parseInt(ROOT_DIRECTORY_ID);
    private static final Pattern PATH_SEPARATOR = Pattern.compile(">");
    private static final Pattern LINE_BREAK = Pattern.compile("[\\r\\n]");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    Placement validate(String answerText, NumberedTree numbering) {
        var answer = parse(answerText);
        var storefrontName = boundedLine(answer, STOREFRONT_NAME, MAX_STOREFRONT_NAME_LENGTH);
        var description = boundedLine(answer, DESCRIPTION, MAX_DESCRIPTION_LENGTH);
        if (isExistingFolderAnswer(answer)) {
            return new ExistingFolderPlacement(storefrontName, description, existingFolderId(answer, numbering));
        }
        if (isNewFolderAnswer(answer)) {
            return new NewFolderPlacement(
                    storefrontName, description, parentFolderId(answer, numbering), newFolderSegments(answer));
        }
        throw new InvalidPlacementAnswerException(
                "The answer must carry either %s alone or %s with %s"
                        .formatted(DIRECTORY_ID, PARENT_DIRECTORY_ID, NEW_FOLDER_PATH));
    }

    private static JsonNode parse(String answerText) {
        JsonNode answer;
        try {
            answer = JSON.readTree(answerText);
        } catch (JacksonException e) {
            throw new InvalidPlacementAnswerException("The answer is not valid JSON", e);
        }
        if (!answer.isObject()) {
            throw new InvalidPlacementAnswerException("The answer is not a JSON object");
        }
        return answer;
    }

    private static boolean isExistingFolderAnswer(JsonNode answer) {
        return answer.has(DIRECTORY_ID) && !answer.has(PARENT_DIRECTORY_ID) && !answer.has(NEW_FOLDER_PATH);
    }

    private static boolean isNewFolderAnswer(JsonNode answer) {
        return !answer.has(DIRECTORY_ID) && answer.has(PARENT_DIRECTORY_ID) && answer.has(NEW_FOLDER_PATH);
    }

    private static String existingFolderId(JsonNode answer, NumberedTree numbering) {
        var number = folderNumber(answer, DIRECTORY_ID);
        return numbering
                .folderIdOf(number)
                .orElseThrow(() -> unknownFolder(DIRECTORY_ID, number));
    }

    private static String parentFolderId(JsonNode answer, NumberedTree numbering) {
        var number = folderNumber(answer, PARENT_DIRECTORY_ID);
        if (number == ROOT_NUMBER) {
            return Folders.ROOT_ID;
        }
        return numbering.folderIdOf(number).orElseThrow(() -> unknownFolder(PARENT_DIRECTORY_ID, number));
    }

    private static int folderNumber(JsonNode answer, String field) {
        var value = requiredText(answer, field).strip();
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new InvalidPlacementAnswerException("%s is not a folder number".formatted(field), e);
        }
    }

    private static List<String> newFolderSegments(JsonNode answer) {
        var path = singleLine(answer, NEW_FOLDER_PATH);
        var segments = Arrays.stream(PATH_SEPARATOR.split(path, -1)).map(String::strip).toList();
        if (segments.size() > MAX_PATH_SEGMENTS) {
            throw new InvalidPlacementAnswerException(
                    "%s has more than %d folders".formatted(NEW_FOLDER_PATH, MAX_PATH_SEGMENTS));
        }
        segments.forEach(PlacementAnswerValidator::requireSaneSegment);
        return segments;
    }

    private static void requireSaneSegment(String segment) {
        if (segment.isEmpty() || segment.length() > MAX_SEGMENT_LENGTH) {
            throw new InvalidPlacementAnswerException("%s has a folder name that is empty or longer than %d characters"
                    .formatted(NEW_FOLDER_PATH, MAX_SEGMENT_LENGTH));
        }
    }

    private static String boundedLine(JsonNode answer, String field, int maxLength) {
        var value = singleLine(answer, field).strip();
        if (value.isEmpty() || value.length() > maxLength) {
            throw new InvalidPlacementAnswerException(
                    "%s must be non-blank and at most %d characters".formatted(field, maxLength));
        }
        return value;
    }

    private static String singleLine(JsonNode answer, String field) {
        var value = requiredText(answer, field);
        if (LINE_BREAK.matcher(value).find()) {
            throw new InvalidPlacementAnswerException("%s contains a line break".formatted(field));
        }
        return value;
    }

    private static String requiredText(JsonNode answer, String field) {
        var value = answer.path(field);
        if (!value.isString()) {
            throw new InvalidPlacementAnswerException("%s is missing or not a string".formatted(field));
        }
        return value.stringValue();
    }

    private static InvalidPlacementAnswerException unknownFolder(String field, int number) {
        return new InvalidPlacementAnswerException("%s %d is not among the offered folders".formatted(field, number));
    }
}
