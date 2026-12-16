package com.platform.storefront.event;

import static com.platform.storefront.support.SupplierEvents.CLIENT_CHANGED;
import static com.platform.storefront.support.SupplierEvents.DEFAULT_PRICE_TYPE_ID;
import static com.platform.storefront.support.SupplierEvents.clientChanged;
import static com.platform.storefront.support.SupplierEvents.envelope;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.support.DynamoDbTables;
import com.platform.storefront.support.IntegrationTest;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AttributeType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserType;

class ClientChangedConsumerIT extends IntegrationTest {

    private static final String EMAIL = "corner.store@example.com";
    private static final String NAME = "Corner store";
    private static final String SUBJECT_ATTRIBUTE = "sub";

    @Autowired
    private ClientRepository clientRepository;

    private String clientId;

    @BeforeEach
    void setUp() {
        clientId = UUID.randomUUID().toString();
    }

    @Test
    void clientChanged_shouldCreateLoginAndClient_whenClientIsNew() {
        publishEvent(envelope(CLIENT_CHANGED, clientChanged(clientId, NAME, EMAIL)));

        var login = awaitLogin();
        var client = awaitClientNamed(subjectOf(login), NAME);

        var expected = new ClientItem(clientId, EMAIL, NAME, DEFAULT_PRICE_TYPE_ID, subjectOf(login));
        expected.setLoginLinkPublishedVersion(ClientItem.LOGIN_LINK_VERSION);
        assertThat(client).isEqualTo(expected);
    }

    @Test
    void clientChanged_shouldStoreLoginLinkedEventWithClient_whenClientIsNew() {
        publishEvent(envelope(CLIENT_CHANGED, clientChanged(clientId, NAME, EMAIL)));

        var subjectId = subjectOf(awaitLogin());
        awaitClientNamed(subjectId, NAME);

        assertThat(tables.items(DynamoDbTables.OUTBOX))
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.get("eventType").s()).isEqualTo("ClientLoginLinked");
                    var envelope = jsonMapper.readTree(item.get("envelope").s());
                    assertThat(envelope.get("payload").get("clientId").asString()).isEqualTo(clientId);
                    assertThat(envelope.get("payload").get("subjectId").asString()).isEqualTo(subjectId);
                });
    }

    @Test
    void clientChanged_shouldSucceedWithExistingSubject_whenLoginAlreadyExists() {
        var existingSubject = subjectOf(cognito.client()
                .adminCreateUser(request -> request
                        .userPoolId(cognito.poolId())
                        .username(EMAIL)
                        .userAttributes(attribute -> attribute.name("email").value(EMAIL)))
                .user());

        publishEvent(envelope(CLIENT_CHANGED, clientChanged(clientId, NAME, EMAIL)));

        var client = awaitClientNamed(existingSubject, NAME);
        awaitConsumed();
        assertThat(client.getClientId()).isEqualTo(clientId);
        assertThat(cognito.allUsers()).hasSize(1);
    }

    @Test
    void clientChanged_shouldCreateOneLogin_whenSameEventDeliveredTwice() {
        var body = publishEvent(envelope(CLIENT_CHANGED, clientChanged(clientId, NAME, EMAIL)));
        bus.publish(CLIENT_CHANGED, body);

        awaitConsumed();

        assertThat(cognito.allUsers()).hasSize(1);
        assertThat(clientRepository.findBySubject(subjectOf(awaitLogin())))
                .map(ClientItem::getClientId)
                .contains(clientId);
    }

    @Test
    void clientChanged_shouldOverwriteClient_whenClientChangesAgain() {
        publishEvent(envelope(CLIENT_CHANGED, clientChanged(clientId, NAME, EMAIL)));
        var subject = subjectOf(awaitLogin());
        awaitClientNamed(subject, NAME);

        publishEvent(envelope(CLIENT_CHANGED, clientChanged(clientId, "Corner store and bakery", EMAIL)));

        var client = awaitClientNamed(subject, "Corner store and bakery");
        assertThat(client.getClientId()).isEqualTo(clientId);
    }

    private UserType awaitLogin() {
        return await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> cognito.getUserByEmail(EMAIL), Optional::isPresent)
                .orElseThrow();
    }

    private ClientItem awaitClientNamed(String subjectId, String name) {
        return await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> clientRepository.findBySubject(subjectId),
                        client -> client.map(ClientItem::getName).filter(name::equals).isPresent())
                .orElseThrow();
    }

    private static String subjectOf(UserType user) {
        return user.attributes()
                .stream()
                .filter(attribute -> SUBJECT_ATTRIBUTE.equals(attribute.name()))
                .map(AttributeType::value)
                .findFirst()
                .orElseThrow();
    }
}
