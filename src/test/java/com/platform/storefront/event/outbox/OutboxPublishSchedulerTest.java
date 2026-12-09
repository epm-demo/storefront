package com.platform.storefront.event.outbox;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OutboxPublishSchedulerTest {

    @Mock
    private OutboxPublisher publisher;

    @InjectMocks
    private OutboxPublishScheduler scheduler;

    @Test
    void publishPendingEvents_shouldPublishOnce_whenFirstBatchIsNotFull() {
        when(publisher.publishNextBatch()).thenReturn(false);

        scheduler.publishPendingEvents();

        verify(publisher, times(1)).publishNextBatch();
    }

    @Test
    void publishPendingEvents_shouldKeepPublishingUntilBatchNotFull_whenBacklogExists() {
        when(publisher.publishNextBatch()).thenReturn(true, true, false);

        scheduler.publishPendingEvents();

        verify(publisher, times(3)).publishNextBatch();
    }

    @Test
    void publishPendingEvents_shouldStopAtBatchCap_whenBacklogNeverDrains() {
        when(publisher.publishNextBatch()).thenReturn(true);

        scheduler.publishPendingEvents();

        verify(publisher, times(10)).publishNextBatch();
    }
}
