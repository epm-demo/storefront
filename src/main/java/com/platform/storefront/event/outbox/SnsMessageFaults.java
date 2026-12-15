package com.platform.storefront.event.outbox;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.SdkException;

public final class SnsMessageFaults {

    private static final Set<String> INVALID_PARAMETER_CODES = Set.of("InvalidParameter", "InvalidParameterValue",
            "ParameterValueInvalid");
    private static final String MESSAGE_SUBJECT = "message";

    private SnsMessageFaults() {}

    public static boolean isCausedByMessage(SdkException failure) {
        return failure instanceof AwsServiceException refusal
                && INVALID_PARAMETER_CODES.contains(errorCode(refusal))
                && errorMessage(refusal).toLowerCase(Locale.ROOT).contains(MESSAGE_SUBJECT);
    }

    public static String errorCode(SdkException failure) {
        if (failure instanceof AwsServiceException refusal) {
            return errorDetails(refusal).map(AwsErrorDetails::errorCode)
                    .orElse("");
        }
        return failure.getClass().getSimpleName();
    }

    private static String errorMessage(AwsServiceException refusal) {
        return errorDetails(refusal).map(AwsErrorDetails::errorMessage)
                .orElse("");
    }

    private static Optional<AwsErrorDetails> errorDetails(AwsServiceException refusal) {
        return Optional.ofNullable(refusal.awsErrorDetails());
    }
}
