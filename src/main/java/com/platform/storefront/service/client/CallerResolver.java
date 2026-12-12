package com.platform.storefront.service.client;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.service.exceptions.UnknownCallerException;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CallerResolver {

    private final ClientLookup clientLookup;

    public ClientItem currentClient() {
        return clientLookup.findBySubject(currentSubject()).orElseThrow(UnknownCallerException::new);
    }

    private static String currentSubject() {
        return Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication())
                .filter(JwtAuthenticationToken.class::isInstance)
                .map(JwtAuthenticationToken.class::cast)
                .map(authentication -> authentication.getToken().getSubject())
                .orElseThrow(UnknownCallerException::new);
    }
}
