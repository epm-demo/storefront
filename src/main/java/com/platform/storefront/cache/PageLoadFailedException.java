package com.platform.storefront.cache;

public class PageLoadFailedException extends RuntimeException {

    public PageLoadFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
