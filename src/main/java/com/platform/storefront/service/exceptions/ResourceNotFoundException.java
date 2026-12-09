package com.platform.storefront.service.exceptions;

public class ResourceNotFoundException extends CodedException {

    public ResourceNotFoundException(String resourceType, String id) {
        super("error.not-found.resource", resourceType, id);
    }
}
