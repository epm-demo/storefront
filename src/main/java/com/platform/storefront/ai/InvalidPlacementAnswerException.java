package com.platform.storefront.ai;

public class InvalidPlacementAnswerException extends RuntimeException {

    public InvalidPlacementAnswerException(String reason) {
        super(reason);
    }

    InvalidPlacementAnswerException(String reason, Throwable cause) {
        super(reason, cause);
    }
}
