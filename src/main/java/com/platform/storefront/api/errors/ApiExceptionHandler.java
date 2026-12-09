package com.platform.storefront.api.errors;

import com.platform.storefront.service.exceptions.CodedException;
import com.platform.storefront.service.exceptions.InvalidCursorException;
import com.platform.storefront.service.exceptions.InvalidRequestException;
import com.platform.storefront.service.exceptions.ResourceNotFoundException;
import com.platform.storefront.service.exceptions.UnknownCallerException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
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

    private ProblemDetail problem(HttpStatus status, CodedException exception) {
        var detail = messageSource.getMessage(exception.code(), exception.arguments(), LocaleContextHolder.getLocale());
        return ProblemDetail.forStatusAndDetail(status, detail);
    }
}
