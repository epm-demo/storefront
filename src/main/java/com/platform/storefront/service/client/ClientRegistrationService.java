package com.platform.storefront.service.client;

import com.platform.storefront.config.CognitoProperties;
import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.ClientRepository;
import com.platform.storefront.service.payload.ClientChangedPayload;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AttributeType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.DeliveryMediumType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UsernameExistsException;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClientRegistrationService {

    private static final String SUBJECT_ATTRIBUTE = "sub";

    private final CognitoIdentityProviderClient cognito;
    private final CognitoProperties cognitoProperties;
    private final ClientRepository clientRepository;
    private final ClientLoginLinkedEvents loginLinkedEvents;

    public void register(ClientChangedPayload client) {
        var clientId = client.clientId().toString();
        var subjectId = subjectOf(loginAttributes(clientId, client.email()), clientId);
        var item = new ClientItem(clientId, client.email(), client.name(), client.priceTypeId().toString(), subjectId);
        item.setLoginLinkPublishedVersion(ClientItem.LOGIN_LINK_VERSION);
        clientRepository.saveWithOutbox(item, loginLinkedEvents.outboxItem(clientId, subjectId));
        log.atInfo()
                .addKeyValue("event", LogEvent.CLIENT_REGISTERED)
                .addKeyValue("clientId", clientId)
                .log("Client stored with a linked login");
    }

    private List<AttributeType> loginAttributes(String clientId, String email) {
        try {
            return createLogin(email);
        } catch (UsernameExistsException e) {
            log.atInfo()
                    .addKeyValue("event", LogEvent.CLIENT_LOGIN_ALREADY_EXISTS)
                    .addKeyValue("clientId", clientId)
                    .log("Login already exists and is reused");
            return existingLogin(email);
        }
    }

    private List<AttributeType> createLogin(String email) {
        return cognito.adminCreateUser(request -> request
                .userPoolId(cognitoProperties.userPoolId())
                .username(email)
                .userAttributes(attribute("email", email), attribute("email_verified", "true"))
                .desiredDeliveryMediums(DeliveryMediumType.EMAIL))
                .user()
                .attributes();
    }

    private List<AttributeType> existingLogin(String email) {
        return cognito.adminGetUser(request -> request.userPoolId(cognitoProperties.userPoolId()).username(email))
                .userAttributes();
    }

    private static String subjectOf(List<AttributeType> attributes, String clientId) {
        return attributes.stream()
                .filter(attribute -> SUBJECT_ATTRIBUTE.equals(attribute.name()))
                .map(AttributeType::value)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Login of client " + clientId + " has no subject"));
    }

    private static AttributeType attribute(String name, String value) {
        return AttributeType.builder().name(name).value(value).build();
    }
}
