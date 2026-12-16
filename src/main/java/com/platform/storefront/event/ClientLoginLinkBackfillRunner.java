package com.platform.storefront.event;

import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.service.client.ClientLoginLinkBackfill;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ClientLoginLinkBackfillRunner {

    private final ClientLoginLinkBackfill backfill;

    @EventListener(ApplicationReadyEvent.class)
    public void backfillOnStartup() {
        try {
            backfill.publishMissing();
        } catch (RuntimeException e) {
            log.atError()
                    .addKeyValue("event", LogEvent.CLIENT_LOGIN_LINK_BACKFILL_FAILED)
                    .setCause(e)
                    .log("Login link backfill failed; the next task start retries it");
        }
    }
}
