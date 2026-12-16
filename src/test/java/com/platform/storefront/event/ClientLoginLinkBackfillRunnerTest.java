package com.platform.storefront.event;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import com.platform.storefront.service.client.ClientLoginLinkBackfill;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ClientLoginLinkBackfillRunnerTest {

    @Mock
    private ClientLoginLinkBackfill backfill;

    @InjectMocks
    private ClientLoginLinkBackfillRunner runner;

    @Test
    void backfillOnStartup_shouldRunBackfill_whenApplicationReady() {
        runner.backfillOnStartup();

        verify(backfill).publishMissing();
    }

    @Test
    void backfillOnStartup_shouldNotFailStartup_whenBackfillFails() {
        doThrow(new IllegalStateException("table unavailable")).when(backfill).publishMissing();

        assertThatCode(runner::backfillOnStartup).doesNotThrowAnyException();
    }
}
