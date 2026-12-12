package com.platform.storefront.service.client;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.platform.storefront.config.CacheProperties;
import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.repositories.ClientRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class ClientLookup {

    private static final long MAX_CACHED_CLIENTS = 10_000;

    private final ClientRepository clientRepository;
    private final Cache<String, ClientItem> clientsBySubject;

    public ClientLookup(ClientRepository clientRepository, CacheProperties cacheProperties) {
        this.clientRepository = clientRepository;
        this.clientsBySubject = Caffeine.newBuilder()
                .expireAfterWrite(cacheProperties.clientTtl())
                .maximumSize(MAX_CACHED_CLIENTS)
                .build();
    }

    public Optional<ClientItem> findBySubject(String subjectId) {
        return Optional.ofNullable(clientsBySubject.getIfPresent(subjectId))
                .or(() -> loadAndRemember(subjectId));
    }

    private Optional<ClientItem> loadAndRemember(String subjectId) {
        var client = clientRepository.findBySubject(subjectId);
        client.ifPresent(found -> clientsBySubject.put(subjectId, found));
        return client;
    }
}
