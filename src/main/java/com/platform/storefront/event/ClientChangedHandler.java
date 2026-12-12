package com.platform.storefront.event;

import com.platform.storefront.service.payload.ClientChangedPayload;
import com.platform.storefront.service.client.ClientRegistrationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ClientChangedHandler implements EventHandler<ClientChangedPayload> {

    private final ClientRegistrationService clientRegistrationService;

    @Override
    public String eventType() {
        return ClientChangedPayload.EVENT_TYPE;
    }

    @Override
    public Class<ClientChangedPayload> payloadType() {
        return ClientChangedPayload.class;
    }

    @Override
    public void handle(ClientChangedPayload payload) {
        clientRegistrationService.register(payload);
    }
}
