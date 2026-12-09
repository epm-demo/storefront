package com.platform.storefront.support;

import java.util.List;
import java.util.Optional;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.VerifiedAttributeType;

public final class CognitoFixture {

    private static final String POOL_NAME = "storefront-test";

    private static final CognitoFixture INSTANCE = new CognitoFixture();

    private final CognitoIdentityProviderClient client;
    private final String poolId;

    private CognitoFixture() {
        client = TestContainers.awsClient(CognitoIdentityProviderClient.builder());
        poolId = client.createUserPool(request -> request
                .poolName(POOL_NAME)
                .autoVerifiedAttributes(VerifiedAttributeType.EMAIL))
                .userPool()
                .id();
    }

    public static CognitoFixture instance() {
        return INSTANCE;
    }

    public String poolId() {
        return poolId;
    }

    public CognitoIdentityProviderClient client() {
        return client;
    }

    public Optional<UserType> getUserByEmail(String email) {
        return client.listUsers(request -> request
                .userPoolId(poolId)
                .filter("email = \"" + email + "\""))
                .users()
                .stream()
                .findFirst();
    }

    public void deleteAllUsers() {
        allUsers().forEach(user -> client.adminDeleteUser(request -> request
                .userPoolId(poolId)
                .username(user.username())));
    }

    private List<UserType> allUsers() {
        return client.listUsersPaginator(request -> request.userPoolId(poolId))
                .users()
                .stream()
                .toList();
    }
}
