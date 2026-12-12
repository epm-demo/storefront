package com.platform.storefront.ai;

class ModelStoppedException extends RuntimeException {

    private final String stopReason;

    ModelStoppedException(String stopReason) {
        super("The model stopped with " + stopReason);
        this.stopReason = stopReason;
    }

    String stopReason() {
        return stopReason;
    }
}
