package com.platform.storefront.service.client;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.storefront.domain.client.ClientItem;
import com.platform.storefront.domain.outbox.OutboxItem;
import com.platform.storefront.repositories.ClientRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ClientLoginLinkBackfillTest {

    private static final OutboxItem OUTBOX_ITEM = new OutboxItem("outbox-1", "ClientLoginLinked", "{}", Instant.EPOCH);

    @Mock
    private ClientRepository clientRepository;

    @Mock
    private ClientLoginLinkedEvents events;

    @InjectMocks
    private ClientLoginLinkBackfill backfill;

    @Test
    void publishMissing_shouldMarkEachClientWithItsEvent_whenClientsLackTheMark() {
        var first = client("client-1", "subject-1");
        var second = client("client-2", "subject-2");
        when(clientRepository.findLoginLinkNotPublished()).thenReturn(List.of(first, second));
        when(events.outboxItem(any(), any())).thenReturn(OUTBOX_ITEM);

        backfill.publishMissing();

        verify(events).outboxItem("client-1", "subject-1");
        verify(events).outboxItem("client-2", "subject-2");
        verify(clientRepository).markLoginLinkPublished("client-1", OUTBOX_ITEM);
        verify(clientRepository).markLoginLinkPublished("client-2", OUTBOX_ITEM);
    }

    @Test
    void publishMissing_shouldDoNothing_whenEveryClientIsMarked() {
        when(clientRepository.findLoginLinkNotPublished()).thenReturn(List.of());

        backfill.publishMissing();

        verify(clientRepository, never()).markLoginLinkPublished(any(), any());
    }

    @Test
    void publishMissing_shouldContinue_whenAnotherTaskAlreadyClaimedAClient() {
        when(clientRepository.findLoginLinkNotPublished())
                .thenReturn(List.of(client("client-1", "subject-1"), client("client-2", "subject-2")));
        when(events.outboxItem(any(), any())).thenReturn(OUTBOX_ITEM);
        when(clientRepository.markLoginLinkPublished("client-1", OUTBOX_ITEM)).thenReturn(false);

        backfill.publishMissing();

        verify(clientRepository).markLoginLinkPublished("client-2", OUTBOX_ITEM);
    }

    private static ClientItem client(String clientId, String subjectId) {
        return new ClientItem(clientId, clientId + "@example.com", "Client", "price-type", subjectId);
    }
}
