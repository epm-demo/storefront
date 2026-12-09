package com.platform.storefront.service.exceptions;

public class UnknownCallerException extends CodedException {

    public UnknownCallerException() {
        super("error.forbidden.unknown-caller");
    }
}
