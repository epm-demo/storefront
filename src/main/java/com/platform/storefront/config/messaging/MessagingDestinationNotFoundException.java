package com.platform.storefront.config.messaging;

public class MessagingDestinationNotFoundException extends IllegalStateException {

    public MessagingDestinationNotFoundException(String message) {
        super(message);
    }
}
