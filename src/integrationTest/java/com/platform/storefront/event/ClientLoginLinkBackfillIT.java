package com.platform.storefront.event;

import static com.platform.storefront.support.ItemFixtures.client;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ClientLoginLinkBackfillIT extends IntegrationTest {

    private static final String CLIENT_ID = "3f9e2a71-5c4b-4d8a-a1e6-9b0c7d2f4e18";
    private static final String SUBJECT_ID = "6a1f0c3e-5b7d-4e92-a8c4-0d2e6f8b1a35";

    @Autowired
    private ClientLoginLinkBackfillRunner runner;

    @Autowired
    private ClientRepository clientRepository;

    @Test
    void backfillOnStartup_shouldPublishLinkOnce_whenClientPredatesTheEvent() {
        clientRepository.save(client(CLIENT_ID, SUBJECT_ID));

        runner.backfillOnStartup();
        runner.backfillOnStartup();

        assertThat(tables.items(DynamoDbTables.OUTBOX))
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.get("eventType").s()).isEqualTo("ClientLoginLinked");
                    var payload = jsonMapper.readTree(item.get("envelope").s()).get("payload");
                    assertThat(payload.get("clientId").asString()).isEqualTo(CLIENT_ID);
                    assertThat(payload.get("subjectId").asString()).isEqualTo(SUBJECT_ID);
                });
        assertThat(clientRepository.findLoginLinkNotPublished()).isEmpty();
    }
}
