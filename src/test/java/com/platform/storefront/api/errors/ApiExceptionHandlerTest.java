package com.platform.storefront.api.errors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.RemoteKeySourceException;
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
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.Spliterators;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.thirdparty.jackson.core.JsonParseException;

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

    @Test
    void handleInvalidBody_shouldListFieldsSortedWithoutValues_whenBodyFieldsInvalid() throws Exception {
        var target = new Object();
        var bindingResult = new BeanPropertyBindingResult(target, "request");
        bindingResult.addError(new FieldError("request", "quantity", "0", false, null, null, "must be positive"));
        bindingResult.addError(new FieldError("request", "lines[0].quantity", "0", false, null, null, "bad"));
        bindingResult.addError(new FieldError("request", "quantity", "0", false, null, null, "again"));
        var method = Paged.class.getDeclaredMethod("list", int.class, int.class);
        var exception = new MethodArgumentNotValidException(new MethodParameter(method, 0), bindingResult);

        var problem = handler.handleInvalidBody(exception);

        assertProblem(problem, HttpStatus.BAD_REQUEST, "Invalid request field: lines[0].quantity, quantity.");
    }

    @Test
    void handleUnreadableBody_shouldReturnBundleMessageWithoutParserDetails_whenBodyMalformed() {
        var exception = new HttpMessageNotReadableException("JSON parse error: Cannot deserialize value",
                new MockHttpInputMessage(new byte[0]));

        var problem = handler.handleUnreadableBody(exception);

        assertProblem(problem, HttpStatus.BAD_REQUEST,
                "The request body is malformed or contains an invalid value.");
    }

    @Test
    void handleInvalidRequest_shouldReturnBundleMessage_whenUnitPriceTooLarge() {
        var problem = handler.handleInvalidRequest(InvalidRequestException.unitPriceTooLarge("product-1", "unit-2"));

        assertProblem(problem, HttpStatus.BAD_REQUEST,
                "The unit price of product product-1, unit unit-2 exceeds the supported limit.");
    }

    @Test
    void handleInvalidRequest_shouldReturnBundleMessage_whenProductNotListed() {
        var problem = handler.handleInvalidRequest(InvalidRequestException.productNotListed("product-1"));

        assertProblem(problem, HttpStatus.BAD_REQUEST,
                "Product product-1 is not listed in the catalog and cannot be ordered.");
    }

    @ParameterizedTest
    @MethodSource("awsNetworkOrTimeoutFailures")
    void handleAwsClientFailure_shouldReturnServiceUnavailableWithoutCause_whenNetworkFailsOrTimesOut(
            SdkClientException failure) {
        var problem = handler.handleAwsClientFailure(failure);

        assertProblem(problem, HttpStatus.SERVICE_UNAVAILABLE,
                "A service the storefront depends on is unavailable. Try again later.");
    }

    @ParameterizedTest
    @MethodSource("awsClientMisconfigurations")
    void handleAwsClientFailure_shouldRethrowForGeneric500_whenFailureIsNotNetworkOrTimeout(
            SdkClientException failure) {
        assertThatThrownBy(() -> handler.handleAwsClientFailure(failure)).isSameAs(failure);
    }

    @Test
    void handleTokenKeysUnreachable_shouldReturnServiceUnavailable_whenJwkSetFetchFails() {
        var failure = new RemoteKeySourceException("Couldn't retrieve JWK set", new IOException("Read timed out"));

        var problem = handler.handleTokenKeysUnreachable(failure);

        assertProblem(problem, HttpStatus.SERVICE_UNAVAILABLE,
                "A service the storefront depends on is unavailable. Try again later.");
    }

    private static Stream<SdkClientException> awsNetworkOrTimeoutFailures() {
        return Stream.of(
                clientFailure("Unable to execute HTTP request", new ConnectException("Connection refused")),
                clientFailure("Unable to execute HTTP request", new UnknownHostException("dynamodb.invalid")),
                clientFailure("Unable to execute HTTP request",
                        new IllegalStateException(new SocketTimeoutException("Read timed out"))),
                ApiCallTimeoutException.create(5000),
                ApiCallAttemptTimeoutException.create(2000));
    }

    private static Stream<SdkClientException> awsClientMisconfigurations() {
        return Stream.of(
                SdkClientException.create("Unable to load credentials from any of the providers"),
                SdkClientException.create("Unable to load region from any of the providers"),
                clientFailure("Unable to unmarshall response", new JsonParseException(null, "Unexpected character")));
    }

    private static SdkClientException clientFailure(String message, Throwable cause) {
        return SdkClientException.builder().message(message).cause(cause).build();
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
