package com.platform.storefront.service.client;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.repositories.ClientRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClientLoginLinkBackfill {

    private final ClientRepository clientRepository;
    private final ClientLoginLinkedEvents events;

    public void publishMissing() {
        clientRepository.findLoginLinkNotPublished().forEach(this::publish);
    }

    private void publish(ClientItem client) {
        var outboxItem = events.outboxItem(client.getClientId(), client.getSubjectId());
        var claimed = clientRepository.markLoginLinkPublished(client.getClientId(), outboxItem);
        if (claimed) {
            log.atInfo()
                    .addKeyValue("event", LogEvent.CLIENT_LOGIN_LINK_BACKFILLED)
                    .addKeyValue("clientId", client.getClientId())
                    .log("Login link published for an existing client");
        }
    }
}
