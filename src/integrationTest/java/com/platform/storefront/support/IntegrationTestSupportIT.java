package com.platform.storefront.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class IntegrationTestSupportIT extends IntegrationTest {

    private static final String UNMAPPED_PATH = "/support-check";

    @Test
    void asSubject_shouldPassAuthentication_whenRequestCarriesMockedJwt() {
        var result = get(asSubject("subject-1"), UNMAPPED_PATH);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void get_shouldBeRejected_whenRequestHasNoToken() {
        var result = mvc.get().uri(UNMAPPED_PATH).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void cognitoFixture_shouldFindUser_whenUserCreatedInTestPool() {
        cognito.client()
                .adminCreateUser(request -> request
                        .userPoolId(cognito.poolId())
                        .username("buyer@example.com")
                        .userAttributes(attribute -> attribute.name("email").value("buyer@example.com")));

        var user = cognito.getUserByEmail("buyer@example.com");

        assertThat(user).isPresent();
    }
}
