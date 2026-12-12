package com.platform.storefront.domain.folder;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

public final class FolderIds {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private FolderIds() {}

    public static String of(String parentId, String name) {
        var source = parentId + "/" + normalize(name);
        return UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String normalize(String name) {
        var composed = Normalizer.normalize(name, Normalizer.Form.NFKC).strip();
        return WHITESPACE.matcher(composed).replaceAll(" ").toLowerCase(Locale.ROOT);
    }
}
