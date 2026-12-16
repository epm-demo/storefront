package com.platform.storefront.service.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class NameBasedUuidTest {

    private static final UUID DNS_NAMESPACE = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8");

    @Test
    void v5_shouldMatchRfcReferenceValue_whenNamespaceIsDns() {
        var uuid = NameBasedUuid.v5(DNS_NAMESPACE, "www.example.com");

        assertThat(uuid).hasToString("2ed6657d-e927-568b-95e1-2665a8aea6a2");
    }

    @Test
    void v5_shouldReturnSameUuid_whenNameRepeats() {
        assertThat(NameBasedUuid.v5(DNS_NAMESPACE, "a:b")).isEqualTo(NameBasedUuid.v5(DNS_NAMESPACE, "a:b"));
    }

    @Test
    void v5_shouldReturnDifferentUuid_whenNameDiffers() {
        assertThat(NameBasedUuid.v5(DNS_NAMESPACE, "a:b")).isNotEqualTo(NameBasedUuid.v5(DNS_NAMESPACE, "a:c"));
    }

    @Test
    void v5_shouldSetVersionFiveAndRfcVariant_whenCreated() {
        var uuid = NameBasedUuid.v5(DNS_NAMESPACE, "any");

        assertThat(uuid.version()).isEqualTo(5);
        assertThat(uuid.variant()).isEqualTo(2);
    }
}
