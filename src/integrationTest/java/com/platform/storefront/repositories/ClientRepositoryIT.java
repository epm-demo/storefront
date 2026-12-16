package com.platform.storefront.repositories;

import static com.platform.storefront.support.ItemFixtures.client;
import static com.platform.storefront.support.ItemFixtures.outbox;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ClientRepositoryIT extends IntegrationTest {

    private static final String CLIENT_ID = "3f9e2a71-5c4b-4d8a-a1e6-9b0c7d2f4e18";
    private static final String OTHER_CLIENT_ID = "8c1d5e90-2b3a-4f67-9d84-6e0a1b7c3f25";
    private static final String SUBJECT_ID = "subject-1";

    @Autowired
    private ClientRepository repository;

    @Test
    void findBySubject_shouldReturnClient_whenSubjectLinked() {
        var stored = client(CLIENT_ID, SUBJECT_ID);
        repository.save(stored);

        var found = repository.findBySubject(SUBJECT_ID);

        assertThat(found).contains(stored);
    }

    @Test
    void findBySubject_shouldReturnEmpty_whenSubjectUnknown() {
        repository.save(client(CLIENT_ID, SUBJECT_ID));

        var found = repository.findBySubject("subject-unknown");

        assertThat(found).isEmpty();
    }

    @Test
    void save_shouldOverwriteClient_whenClientIdExists() {
        repository.save(client(CLIENT_ID, SUBJECT_ID));
        var renamed = client(CLIENT_ID, SUBJECT_ID);
        renamed.setName("Renamed client");

        repository.save(renamed);

        assertThat(repository.findBySubject(SUBJECT_ID)).contains(renamed);
    }

    @Test
    void findLoginLinkNotPublished_shouldReturnOnlyUnmarkedClients_whenSomeAreMarked() {
        var unmarked = client(CLIENT_ID, SUBJECT_ID);
        var marked = client(OTHER_CLIENT_ID, "subject-2");
        marked.setLoginLinkPublishedVersion(ClientItem.LOGIN_LINK_VERSION);
        repository.save(unmarked);
        repository.save(marked);

        var found = repository.findLoginLinkNotPublished();

        assertThat(found).containsExactly(unmarked);
    }

    @Test
    void markLoginLinkPublished_shouldMarkClientAndStoreEvent_whenClientNotMarked() {
        var stored = client(CLIENT_ID, SUBJECT_ID);
        repository.save(stored);

        var applied = repository.markLoginLinkPublished(CLIENT_ID, outbox("ClientLoginLinked"));

        assertThat(applied).isTrue();
        assertThat(repository.findBySubject(SUBJECT_ID)).get().satisfies(client -> {
            assertThat(client.getLoginLinkPublishedVersion()).isEqualTo(ClientItem.LOGIN_LINK_VERSION);
            assertThat(client.getName()).isEqualTo(stored.getName());
        });
        assertThat(tables.items(DynamoDbTables.OUTBOX)).hasSize(1);
    }

    @Test
    void markLoginLinkPublished_shouldStoreNothing_whenClientAlreadyMarked() {
        var stored = client(CLIENT_ID, SUBJECT_ID);
        stored.setLoginLinkPublishedVersion(ClientItem.LOGIN_LINK_VERSION);
        repository.save(stored);

        var applied = repository.markLoginLinkPublished(CLIENT_ID, outbox("ClientLoginLinked"));

        assertThat(applied).isFalse();
        assertThat(tables.items(DynamoDbTables.OUTBOX)).isEmpty();
    }

    @Test
    void markLoginLinkPublished_shouldStoreNothing_whenClientDoesNotExist() {
        var applied = repository.markLoginLinkPublished(CLIENT_ID, outbox("ClientLoginLinked"));

        assertThat(applied).isFalse();
        assertThat(tables.items(DynamoDbTables.CLIENTS)).isEmpty();
        assertThat(tables.items(DynamoDbTables.OUTBOX)).isEmpty();
    }

    @Test
    void markLoginLinkPublished_shouldApplyOnce_whenTwoTasksRace() throws Exception {
        repository.save(client(CLIENT_ID, SUBJECT_ID));

        try (var executor = Executors.newFixedThreadPool(3)) {
            var results = executor.invokeAll(IntStream.range(0, 3)
                    .<Callable<Boolean>>mapToObj(i -> () -> repository.markLoginLinkPublished(CLIENT_ID,
                            outbox("ClientLoginLinked")))
                    .toList());
            var applied = 0;
            for (var result : results) {
                applied += result.get() ? 1 : 0;
            }
            assertThat(applied).isEqualTo(1);
        }
        assertThat(tables.items(DynamoDbTables.OUTBOX)).hasSize(1);
    }

    @Test
    void saveWithOutbox_shouldStoreClientAndEventTogether_whenCalled() {
        var stored = client(CLIENT_ID, SUBJECT_ID);

        repository.saveWithOutbox(stored, outbox("ClientLoginLinked"));

        assertThat(repository.findBySubject(SUBJECT_ID)).contains(stored);
        assertThat(tables.items(DynamoDbTables.OUTBOX)).hasSize(1);
    }

    @Test
    void markLoginLinkPublished_shouldApply_whenClientHoldsOlderVersion() {
        var stored = client(CLIENT_ID, SUBJECT_ID);
        stored.setLoginLinkPublishedVersion(ClientItem.LOGIN_LINK_VERSION - 1);
        repository.save(stored);

        assertThat(repository.findLoginLinkNotPublished()).containsExactly(stored);
        var applied = repository.markLoginLinkPublished(CLIENT_ID, outbox("ClientLoginLinked"));

        assertThat(applied).isTrue();
        assertThat(repository.findLoginLinkNotPublished()).isEmpty();
    }
}
