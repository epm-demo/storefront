package com.platform.storefront.service.exceptions;

public abstract class CodedException extends RuntimeException {

    private final String code;
    private final transient Object[] arguments;

    protected CodedException(String code, Object... arguments) {
        super(code);
        this.code = code;
        this.arguments = arguments.clone();
    }

    public String code() {
        return code;
    }

    public Object[] arguments() {
        return arguments.clone();
    }
}
