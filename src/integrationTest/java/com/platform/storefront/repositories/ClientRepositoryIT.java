package com.platform.storefront.repositories;

import static com.platform.storefront.support.ItemFixtures.client;
import static org.assertj.core.api.Assertions.assertThat;

import com.platform.storefront.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ClientRepositoryIT extends IntegrationTest {

    private static final String CLIENT_ID = "3f9e2a71-5c4b-4d8a-a1e6-9b0c7d2f4e18";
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
}
