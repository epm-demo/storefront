package com.platform.storefront.ai;

import static com.platform.storefront.ai.AnswerFields.DESCRIPTION;
import static com.platform.storefront.ai.AnswerFields.DIRECTORY_ID;
import static com.platform.storefront.ai.AnswerFields.NEW_FOLDER_PATH;
import static com.platform.storefront.ai.AnswerFields.PARENT_DIRECTORY_ID;
import static com.platform.storefront.ai.AnswerFields.ROOT_DIRECTORY_ID;
import static com.platform.storefront.ai.AnswerFields.STOREFRONT_NAME;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.JsonOutputFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
class PlacementSchemaFactory {

    static final String ANY_OF = "anyOf";
    static final String TYPE = "type";
    static final String PROPERTIES = "properties";
    static final String REQUIRED = "required";
    static final String ADDITIONAL_PROPERTIES = "additionalProperties";
    static final String ENUM = "enum";

    private static final String OBJECT_TYPE = "object";
    private static final String STRING_TYPE = "string";
    private static final String DESCRIPTION_KEY = "description";

    JsonOutputFormat create(NumberedTree numbering) {
        var branches = new ArrayList<Map<String, Object>>();
        if (!numbering.isEmpty()) {
            branches.add(existingFolderBranch(numbering));
        }
        branches.add(newFolderBranch(numbering));
        var schema = JsonOutputFormat.Schema.builder()
                .putAdditionalProperty(ANY_OF, JsonValue.from(branches))
                .build();
        return JsonOutputFormat.builder().schema(schema).build();
    }

    private static Map<String, Object> existingFolderBranch(NumberedTree numbering) {
        var properties = namingProperties();
        properties.put(DIRECTORY_ID, idEnum("Number of the existing folder the product goes into", numbering.ids()));
        return objectOf(properties);
    }

    private static Map<String, Object> newFolderBranch(NumberedTree numbering) {
        var parentIds = new ArrayList<String>();
        parentIds.add(ROOT_DIRECTORY_ID);
        parentIds.addAll(numbering.ids());
        var properties = namingProperties();
        properties.put(
                PARENT_DIRECTORY_ID,
                idEnum("Number of the existing folder to create the new folder in, or 0 for the top level", parentIds));
        properties.put(
                NEW_FOLDER_PATH, text("Name of the new folder; nested new folders are separated by ' > '"));
        return objectOf(properties);
    }

    private static Map<String, Object> namingProperties() {
        var properties = new LinkedHashMap<String, Object>();
        properties.put(STOREFRONT_NAME, text("Short customer-facing product name in sentence case"));
        properties.put(DESCRIPTION, text("One-sentence customer-facing product description"));
        return properties;
    }

    private static Map<String, Object> objectOf(Map<String, Object> properties) {
        return Map.of(
                TYPE, OBJECT_TYPE,
                PROPERTIES, properties,
                REQUIRED, List.copyOf(properties.keySet()),
                ADDITIONAL_PROPERTIES, false);
    }

    private static Map<String, Object> idEnum(String description, List<String> ids) {
        return Map.of(TYPE, STRING_TYPE, DESCRIPTION_KEY, description, ENUM, ids);
    }

    private static Map<String, Object> text(String description) {
        return Map.of(TYPE, STRING_TYPE, DESCRIPTION_KEY, description);
    }
}
