package com.platform.storefront.ai;

import static com.platform.storefront.ai.AnswerFields.DESCRIPTION;
import static com.platform.storefront.ai.AnswerFields.DIRECTORY_ID;
import static com.platform.storefront.ai.AnswerFields.NEW_FOLDER_PATH;
import static com.platform.storefront.ai.AnswerFields.PARENT_DIRECTORY_ID;
import static com.platform.storefront.ai.AnswerFields.ROOT_DIRECTORY_ID;
import static com.platform.storefront.ai.AnswerFields.STOREFRONT_NAME;

import com.google.genai.types.Schema;
import com.google.genai.types.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
class PlacementSchemaFactory {

    Schema create(NumberedTree numbering) {
        var newFolderBranch = newFolderBranch(numbering);
        if (numbering.isEmpty()) {
            return Schema.builder().anyOf(newFolderBranch).build();
        }
        return Schema.builder()
                .anyOf(existingFolderBranch(numbering), newFolderBranch)
                .build();
    }

    private static Schema existingFolderBranch(NumberedTree numbering) {
        var properties = namingProperties();
        properties.put(DIRECTORY_ID, idEnum("Number of the existing folder the product goes into", numbering.ids()));
        return objectOf(properties);
    }

    private static Schema newFolderBranch(NumberedTree numbering) {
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

    private static Map<String, Schema> namingProperties() {
        var properties = new LinkedHashMap<String, Schema>();
        properties.put(STOREFRONT_NAME, text("Short customer-facing product name in sentence case"));
        properties.put(DESCRIPTION, text("One-sentence customer-facing product description"));
        return properties;
    }

    private static Schema objectOf(Map<String, Schema> properties) {
        var fieldNames = List.copyOf(properties.keySet());
        return Schema.builder()
                .type(Type.Known.OBJECT)
                .properties(properties)
                .required(fieldNames)
                .propertyOrdering(fieldNames)
                .build();
    }

    private static Schema idEnum(String description, List<String> ids) {
        return Schema.builder()
                .type(Type.Known.STRING)
                .description(description)
                .enum_(ids)
                .build();
    }

    private static Schema text(String description) {
        return Schema.builder()
                .type(Type.Known.STRING)
                .description(description)
                .build();
    }
}
