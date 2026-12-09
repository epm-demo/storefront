package com.platform.storefront.event;

import com.platform.storefront.logging.LogEvent;
import io.awspring.cloud.sqs.annotation.SqsListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnBooleanProperty("storefront.consumer.enabled")
@RequiredArgsConstructor
public class StorefrontQueueListener {

    private final EventDispatcher dispatcher;

    @SqsListener("${storefront.aws.queue-name}")
    public void onMessage(String body) {
        try {
            dispatcher.dispatch(body);
        } catch (UnprocessableEventException e) {
            logUnprocessable(e);
            throw e;
        } catch (RuntimeException e) {
            log.atError()
                    .addKeyValue("event", LogEvent.QUEUE_MESSAGE_FAILED)
                    .setCause(e)
                    .log("Message failed and is left for redelivery");
            throw e;
        }
    }

    private void logUnprocessable(UnprocessableEventException e) {
        var entry = log.atError()
                .addKeyValue("event", LogEvent.QUEUE_MESSAGE_UNPROCESSABLE)
                .addKeyValue("reason", e.getMessage());
        if (e.getCause() != null) {
            entry = entry.addKeyValue("causeType", e.getCause().getClass().getSimpleName());
        }
        entry.log("Message cannot be processed and is left for the dead-letter queue");
    }
}
