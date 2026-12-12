package com.platform.storefront.api.errors;

import com.nimbusds.jose.RemoteKeySourceException;
import com.platform.storefront.logging.LogEvent;
import com.platform.storefront.service.exceptions.CodedException;
import com.platform.storefront.service.exceptions.InvalidCursorException;
import com.platform.storefront.service.exceptions.InvalidRequestException;
import com.platform.storefront.service.exceptions.ResourceNotFoundException;
import com.platform.storefront.service.exceptions.UnknownCallerException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import java.io.IOException;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.thirdparty.jackson.core.JacksonException;

@Slf4j
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class ApiExceptionHandler {

    private final MessageSource messageSource;

    @ExceptionHandler(UnknownCallerException.class)
    public ProblemDetail handleUnknownCaller(UnknownCallerException exception) {
        return problem(HttpStatus.FORBIDDEN, exception);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, exception);
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ProblemDetail handleInvalidRequest(InvalidRequestException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception);
    }

    @ExceptionHandler(InvalidCursorException.class)
    public ProblemDetail handleInvalidCursor(InvalidCursorException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException exception) {
        var parameters = exception.getConstraintViolations()
                .stream()
                .map(this::parameterName)
                .distinct()
                .sorted()
                .collect(Collectors.joining(", "));
        return badRequest("error.bad-request.invalid-parameter", parameters);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleInvalidBody(MethodArgumentNotValidException exception) {
        var fields = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(FieldError::getField)
                .distinct()
                .sorted()
                .collect(Collectors.joining(", "));
        return badRequest("error.bad-request.invalid-body-field", fields);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableBody(HttpMessageNotReadableException exception) {
        return badRequest("error.bad-request.unreadable-body");
    }

    @ExceptionHandler(SdkClientException.class)
    public ProblemDetail handleAwsClientFailure(SdkClientException exception) {
        if (isNetworkOrTimeoutFailure(exception)) {
            return dependencyUnavailable(exception);
        }
        log.atError()
                .addKeyValue("causeType", exception.getClass().getSimpleName())
                .setCause(exception)
                .log("AWS client failed without reaching the service");
        throw exception;
    }

    @ExceptionHandler(RemoteKeySourceException.class)
    public ProblemDetail handleTokenKeysUnreachable(RemoteKeySourceException exception) {
        return dependencyUnavailable(exception);
    }

    private ProblemDetail dependencyUnavailable(Exception exception) {
        log.atWarn()
                .addKeyValue("event", LogEvent.AWS_DEPENDENCY_UNAVAILABLE)
                .addKeyValue("causeType", exception.getClass().getSimpleName())
                .setCause(exception)
                .log("Dependency unreachable, answering 503");
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "error.service-unavailable.dependency");
    }

    private static boolean isNetworkOrTimeoutFailure(SdkClientException exception) {
        return exception instanceof ApiCallTimeoutException
                || exception instanceof ApiCallAttemptTimeoutException
                || Stream.iterate((Throwable) exception, Objects::nonNull, Throwable::getCause)
                        .anyMatch(ApiExceptionHandler::isTransportFailure);
    }

    private static boolean isTransportFailure(Throwable cause) {
        return cause instanceof IOException && !(cause instanceof JacksonException);
    }

    private String parameterName(ConstraintViolation<?> violation) {
        return StreamSupport.stream(violation.getPropertyPath().spliterator(), false)
                .map(Path.Node::getName)
                .reduce((previous, current) -> current)
                .orElse("");
    }

    private ProblemDetail badRequest(String code, Object... arguments) {
        return problem(HttpStatus.BAD_REQUEST, code, arguments);
    }

    private ProblemDetail problem(HttpStatus status, CodedException exception) {
        return problem(status, exception.code(), exception.arguments());
    }

    private ProblemDetail problem(HttpStatus status, String code, Object... arguments) {
        var detail = messageSource.getMessage(code, arguments, LocaleContextHolder.getLocale());
        return ProblemDetail.forStatusAndDetail(status, detail);
    }
}
