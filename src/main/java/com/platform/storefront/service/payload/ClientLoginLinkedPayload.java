package com.platform.storefront.service.payload;

public record ClientLoginLinkedPayload(String clientId, String subjectId) {

    public static final String EVENT_TYPE = "ClientLoginLinked";
}
