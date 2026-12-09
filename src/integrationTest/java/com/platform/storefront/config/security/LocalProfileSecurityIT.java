package com.platform.storefront.config.security;

import static com.platform.storefront.support.ItemFixtures.PRICE_TYPE_ID;
import static com.platform.storefront.support.ItemFixtures.newClient;
import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.folder.FolderIds;
import com.platform.storefront.domain.folder.FolderItem;
import com.platform.storefront.domain.folder.Folders;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.repositories.FolderRepository;
import com.platform.storefront.support.IntegrationTest;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@ActiveProfiles("local")
@DirtiesContext
class LocalProfileSecurityIT extends IntegrationTest {

    private static final String FOLDER_NAME = "Groceries";

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private FolderRepository folderRepository;

    private ClientItem client;

    @BeforeEach
    void setUp() {
        client = newClient(PRICE_TYPE_ID);
        clientRepository.save(client);
        folderRepository.createIfAbsent(
                new FolderItem(FolderIds.of(Folders.ROOT_ID, FOLDER_NAME), FOLDER_NAME, Folders.ROOT_ID));
    }

    @Test
    void getFolderTree_shouldResolveCallerFromUnverifiedToken_whenLocalProfileActive() {
        var token = unsignedToken(new JWTClaimsSet.Builder().subject(client.getSubjectId()).build());

        var result = getFolders(token);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).get("folders").get(0).get("name").asString()).isEqualTo(FOLDER_NAME);
    }

    @Test
    void getFolderTree_shouldAnswer403_whenUnverifiedTokenSubjectUnknown() {
        var token = unsignedToken(new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString()).build());

        var result = getFolders(token);

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void getFolderTree_shouldAnswer401_whenUnverifiedTokenExpired() {
        var token = unsignedToken(new JWTClaimsSet.Builder()
                .subject(client.getSubjectId())
                .expirationTime(Date.from(Instant.now().minusSeconds(60)))
                .build());

        var result = getFolders(token);

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private MvcTestResult getFolders(String token) {
        return mvc.get().uri("/folders").header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private static String unsignedToken(JWTClaimsSet claims) {
        return new PlainJWT(claims).serialize();
    }
}
