package com.platform.storefront.service.outbox;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

public final class NameBasedUuid {

    private static final int VERSION_MASK = 0x0f;
    private static final int VERSION_5 = 0x50;
    private static final int VARIANT_MASK = 0x3f;
    private static final int VARIANT_RFC_4122 = 0x80;
    private static final int UUID_BYTES = 16;

    private NameBasedUuid() {}

    public static UUID v5(UUID namespace, String name) {
        var digest = sha1();
        digest.update(toBytes(namespace));
        digest.update(name.getBytes(StandardCharsets.UTF_8));
        var hash = digest.digest();
        hash[6] = (byte) ((hash[6] & VERSION_MASK) | VERSION_5);
        hash[8] = (byte) ((hash[8] & VARIANT_MASK) | VARIANT_RFC_4122);
        var buffer = ByteBuffer.wrap(hash, 0, UUID_BYTES);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    private static MessageDigest sha1() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is not available", e);
        }
    }

    private static byte[] toBytes(UUID uuid) {
        return ByteBuffer.allocate(UUID_BYTES)
                .putLong(uuid.getMostSignificantBits())
                .putLong(uuid.getLeastSignificantBits())
                .array();
    }
}
