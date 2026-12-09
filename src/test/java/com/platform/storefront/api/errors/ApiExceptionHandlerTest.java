package com.platform.storefront.api.errors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.platform.storefront.service.exceptions.InvalidCursorException;
import com.platform.storefront.service.exceptions.InvalidRequestException;
import com.platform.storefront.service.exceptions.ResourceNotFoundException;
import com.platform.storefront.service.exceptions.UnknownCallerException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import jakarta.validation.Validation;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.Spliterators;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

class ApiExceptionHandlerTest {

    private ApiExceptionHandler handler;

    @BeforeEach
    void createHandler() {
        var messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("messages");
        messageSource.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messageSource.setFallbackToSystemLocale(false);
        handler = new ApiExceptionHandler(messageSource);
    }

    @Test
    void handleUnknownCaller_shouldReturnForbiddenWithBundleMessage_whenCallerNotLinked() {
        var problem = handler.handleUnknownCaller(new UnknownCallerException());

        assertProblem(problem, HttpStatus.FORBIDDEN, "The caller is not linked to a client.");
    }

    @Test
    void handleNotFound_shouldReturnNotFoundWithResourceAndId_whenResourceMissing() {
        var problem = handler.handleNotFound(new ResourceNotFoundException("Order", "order-7"));

        assertProblem(problem, HttpStatus.NOT_FOUND, "Order order-7 was not found.");
    }

    @Test
    void handleInvalidRequest_shouldReturnBadRequestWithArguments_whenUnitUnknown() {
        var problem = handler.handleInvalidRequest(InvalidRequestException.unknownUnit("product-1", "unit-2"));

        assertProblem(problem, HttpStatus.BAD_REQUEST, "Unit unit-2 does not exist for product product-1.");
    }

    @Test
    void handleInvalidRequest_shouldReturnBadRequestWithPeriod_whenReportPeriodInvalid() {
        var problem = handler.handleInvalidRequest(
                InvalidRequestException.invalidReportPeriod("2026-02-01", "2026-01-01"));

        assertProblem(problem, HttpStatus.BAD_REQUEST,
                "The report period is invalid: the start date 2026-02-01 is after the end date 2026-01-01.");
    }

    @Test
    void handleInvalidCursor_shouldReturnBadRequestWithBundleMessage_whenCursorInvalid() {
        var problem = handler.handleInvalidCursor(new InvalidCursorException());

        assertProblem(problem, HttpStatus.BAD_REQUEST, "The cursor is invalid.");
    }

    @Test
    void handleConstraintViolation_shouldNameParameterAndOmitValue_whenSingleParameterInvalid() throws Exception {
        var exception = violationsFor(7777, 1);

        var problem = handler.handleConstraintViolation(exception);

        assertProblem(problem, HttpStatus.BAD_REQUEST, "Invalid request parameter: limit.");
        assertThat(problem.getDetail()).doesNotContain("7777");
    }

    @Test
    void handleConstraintViolation_shouldListParametersSorted_whenSeveralInvalid() throws Exception {
        var exception = violationsFor(7777, -5);

        var problem = handler.handleConstraintViolation(exception);

        assertProblem(problem, HttpStatus.BAD_REQUEST, "Invalid request parameter: limit, offset.");
    }

    @Test
    void handleConstraintViolation_shouldListParameterOnce_whenItHasSeveralViolations() throws Exception {
        var exception = violationsFor(1, -5);

        var problem = handler.handleConstraintViolation(exception);

        assertProblem(problem, HttpStatus.BAD_REQUEST, "Invalid request parameter: offset.");
    }

    @Test
    void handleConstraintViolation_shouldRenderEmptyName_whenPropertyPathHasNoNodes() {
        var path = mock(Path.class);
        when(path.spliterator()).thenReturn(Spliterators.emptySpliterator());
        ConstraintViolation<?> violation = mock(ConstraintViolation.class);
        when(violation.getPropertyPath()).thenReturn(path);

        var problem = handler
                .handleConstraintViolation(new ConstraintViolationException(Set.<ConstraintViolation<?>>of(violation)));

        assertProblem(problem, HttpStatus.BAD_REQUEST, "Invalid request parameter: .");
    }

    private static ConstraintViolationException violationsFor(int limit, int offset) throws Exception {
        var validator = Validation.buildDefaultValidatorFactory().getValidator();
        var method = Paged.class.getDeclaredMethod("list", int.class, int.class);
        var violations = validator.forExecutables()
                .validateParameters(new Paged(), method, new Object[]{limit, offset});
        return new ConstraintViolationException(violations);
    }

    static class Paged {

        void list(@Max(100) int limit, @Min(1) @Positive int offset) {}
    }

    private static void assertProblem(ProblemDetail problem, HttpStatus status, String detail) {
        assertThat(problem.getStatus()).isEqualTo(status.value());
        assertThat(problem.getDetail()).isEqualTo(detail);
    }
}
