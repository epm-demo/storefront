package com.platform.storefront.service.exceptions;

public class InvalidCursorException extends CodedException {

    public InvalidCursorException() {
        super("error.bad-request.invalid-cursor");
    }
}
