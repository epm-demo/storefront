package com.platform.storefront.event;

interface EventHandler<T> {

    String eventType();

    Class<T> payloadType();

    void handle(T payload);
}
