package com.platform.storefront.service.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.config.CognitoProperties;
import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.service.payload.ClientChangedPayload;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminCreateUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminCreateUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminGetUserRequest;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AdminGetUserResponse;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AttributeType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.CognitoIdentityProviderException;
import software.amazon.awssdk.services.cognitoidentityprovider.model.DeliveryMediumType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UsernameExistsException;

@ExtendWith(MockitoExtension.class)
class ClientRegistrationServiceTest {

    private static final String USER_POOL_ID = "local_testpool";
    private static final UUID CLIENT_ID = UUID.fromString("3b2f6c1e-8d4a-4e7b-9c05-1a6e2d8f4b37");
    private static final UUID PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");
    private static final String EMAIL = "buyer@example.com";
    private static final String NAME = "Corner Shop";
    private static final String NEW_SUBJECT = "6a1f0c3e-5b7d-4e92-a8c4-0d2e6f8b1a35";
    private static final String EXISTING_SUBJECT = "d9b3e5f7-1a2c-4d6e-8f0a-3c5e7a9b1d24";
    private static final OutboxItem OUTBOX_ITEM = new OutboxItem("outbox-1", "ClientLoginLinked", "{}", Instant.EPOCH);

    @Mock
    private CognitoIdentityProviderClient cognito;

    @Mock
    private ClientRepository clientRepository;

    @Spy
    private CognitoProperties cognitoProperties = new CognitoProperties(USER_POOL_ID);

    @Mock
    private ClientLoginLinkedEvents loginLinkedEvents;

    @InjectMocks
    private ClientRegistrationService service;

    @Test
    void register_shouldStoreClientLinkedToNewLogin_whenLoginCreated() {
        givenCreatedLogin(subject(NEW_SUBJECT));
        givenLoginLinkedEvent(NEW_SUBJECT);

        service.register(client());

        verify(clientRepository).saveWithOutbox(linkedClient(NEW_SUBJECT), OUTBOX_ITEM);
    }

    @Test
    void register_shouldStoreClientAndLoginLinkedEventTogether_whenLoginAlreadyExists() {
        givenExistingLogin(subject(EXISTING_SUBJECT));
        givenLoginLinkedEvent(EXISTING_SUBJECT);

        service.register(client());

        verify(clientRepository).saveWithOutbox(linkedClient(EXISTING_SUBJECT), OUTBOX_ITEM);
    }

    @Test
    void register_shouldCreateVerifiedLoginForClientEmail_whenClientIsNew() {
        givenCreatedLogin(subject(NEW_SUBJECT));
        givenLoginLinkedEvent(NEW_SUBJECT);

        service.register(client());

        var request = createLoginRequest();
        assertThat(request.userPoolId()).isEqualTo(USER_POOL_ID);
        assertThat(request.username()).isEqualTo(EMAIL);
        assertThat(request.userAttributes()).containsExactly(attribute("email", EMAIL),
                attribute("email_verified", "true"));
        assertThat(request.desiredDeliveryMediums()).containsExactly(DeliveryMediumType.EMAIL);
    }

    @Test
    void register_shouldLookUpLoginByEmail_whenLoginAlreadyExists() {
        givenExistingLogin(subject(EXISTING_SUBJECT));
        givenLoginLinkedEvent(EXISTING_SUBJECT);

        service.register(client());

        var captor = ArgumentCaptor.<Consumer<AdminGetUserRequest.Builder>>captor();
        verify(cognito).adminGetUser(captor.capture());
        var builder = AdminGetUserRequest.builder();
        captor.getValue().accept(builder);
        assertThat(builder.build())
                .extracting(AdminGetUserRequest::userPoolId, AdminGetUserRequest::username)
                .containsExactly(USER_POOL_ID, EMAIL);
    }

    @Test
    void register_shouldThrow_whenLoginHasNoSubject() {
        givenCreatedLogin(attribute("email", EMAIL));

        assertThatThrownBy(() -> service.register(client()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Login of client %s has no subject", CLIENT_ID);
        verify(clientRepository, never()).saveWithOutbox(any(), any());
    }

    @Test
    void register_shouldThrow_whenExistingLoginHasNoSubject() {
        givenExistingLogin(attribute("email", EMAIL));

        assertThatThrownBy(() -> service.register(client())).isInstanceOf(IllegalStateException.class);
        verify(clientRepository, never()).saveWithOutbox(any(), any());
    }

    @Test
    void register_shouldPropagateAndStoreNothing_whenLoginServiceFails() {
        var failure = CognitoIdentityProviderException.builder().message("service unavailable").build();
        when(cognito.adminCreateUser(createUserRequest())).thenThrow(failure);

        assertThatThrownBy(() -> service.register(client())).isSameAs(failure);
        verify(clientRepository, never()).saveWithOutbox(any(), any());
    }

    private void givenLoginLinkedEvent(String subjectId) {
        when(loginLinkedEvents.outboxItem(CLIENT_ID.toString(), subjectId)).thenReturn(OUTBOX_ITEM);
    }

    private static ClientItem linkedClient(String subjectId) {
        var client = new ClientItem(CLIENT_ID.toString(), EMAIL, NAME, PRICE_TYPE_ID.toString(), subjectId);
        client.setLoginLinkPublishedVersion(ClientItem.LOGIN_LINK_VERSION);
        return client;
    }

    private void givenCreatedLogin(AttributeType... attributes) {
        var user = UserType.builder().username(EMAIL).attributes(attributes).build();
        when(cognito.adminCreateUser(createUserRequest()))
                .thenReturn(AdminCreateUserResponse.builder().user(user).build());
    }

    private void givenExistingLogin(AttributeType... attributes) {
        when(cognito.adminCreateUser(createUserRequest()))
                .thenThrow(UsernameExistsException.builder().message("User account already exists").build());
        when(cognito.adminGetUser(ArgumentMatchers.<Consumer<AdminGetUserRequest.Builder>>any()))
                .thenReturn(AdminGetUserResponse.builder().username(EMAIL).userAttributes(attributes).build());
    }

    private AdminCreateUserRequest createLoginRequest() {
        var captor = ArgumentCaptor.<Consumer<AdminCreateUserRequest.Builder>>captor();
        verify(cognito).adminCreateUser(captor.capture());
        var builder = AdminCreateUserRequest.builder();
        captor.getValue().accept(builder);
        return builder.build();
    }

    private static Consumer<AdminCreateUserRequest.Builder> createUserRequest() {
        return ArgumentMatchers.any();
    }

    private static AttributeType subject(String subjectId) {
        return attribute("sub", subjectId);
    }

    private static AttributeType attribute(String name, String value) {
        return AttributeType.builder().name(name).value(value).build();
    }

    private static ClientChangedPayload client() {
        return new ClientChangedPayload(CLIENT_ID, NAME, EMAIL, PRICE_TYPE_ID);
    }
}
