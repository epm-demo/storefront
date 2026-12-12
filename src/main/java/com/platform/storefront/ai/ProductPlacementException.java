package com.platform.storefront.ai;

public class ProductPlacementException extends RuntimeException {

    private static final String FAILURE = "Product placement with model %s failed after %d attempt(s)";
    private static final String BULKHEAD_REJECTED = "Product placement with model %s was rejected: all model call slots are busy";
    private static final String MISCONFIGURED = "Product placement with model %s is not configured; check the AI settings";
    private static final String UNEXPECTED_FAILURE = "Product placement with model %s failed after %d attempt(s): %s";

    private ProductPlacementException(String message) {
        super(message);
    }

    private ProductPlacementException(String message, Throwable cause) {
        super(message, cause);
    }

    static ProductPlacementException failedAfterAttempts(String model, int attempts, Throwable cause) {
        return new ProductPlacementException(FAILURE.formatted(model, attempts), cause);
    }

    static ProductPlacementException rejectedByBulkhead(String model, Throwable cause) {
        return new ProductPlacementException(BULKHEAD_REJECTED.formatted(model), cause);
    }

    static ProductPlacementException misconfigured(String model) {
        return new ProductPlacementException(MISCONFIGURED.formatted(model));
    }

    static ProductPlacementException failedWith(String model, int attempts, Throwable failure) {
        return new ProductPlacementException(
                UNEXPECTED_FAILURE.formatted(model, attempts, failure.getClass().getSimpleName()));
    }

    static ProductPlacementException rejectedByModelApi(String model, int attempts, int httpStatus, String errorType) {
        return new ProductPlacementException(
                FAILURE.formatted(model, attempts) + "; the model API answered " + httpStatus + " " + errorType);
    }

    static ProductPlacementException stoppedWithoutAnswer(String model, int attempts, String stopReason) {
        return new ProductPlacementException(
                FAILURE.formatted(model, attempts) + "; the model stopped with " + stopReason + " before answering");
    }
}
