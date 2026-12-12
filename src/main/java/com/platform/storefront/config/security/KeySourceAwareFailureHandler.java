package com.platform.storefront.config.security;

import com.nimbusds.jose.RemoteKeySourceException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.authentication.AuthenticationEntryPointFailureHandler;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

@RequiredArgsConstructor
class KeySourceAwareFailureHandler implements AuthenticationFailureHandler {

    private final AuthenticationFailureHandler bearerTokenFailureHandler = new AuthenticationEntryPointFailureHandler(
            new BearerTokenAuthenticationEntryPoint());

    private final HandlerExceptionResolver exceptionResolver;

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException, ServletException {
        var keySourceFailure = keySourceFailure(exception);
        if (keySourceFailure.isPresent()) {
            answerDependencyUnavailable(request, response, keySourceFailure.get(), exception);
        } else {
            bearerTokenFailureHandler.onAuthenticationFailure(request, response, exception);
        }
    }

    private void answerDependencyUnavailable(HttpServletRequest request, HttpServletResponse response,
            RemoteKeySourceException keySourceFailure, AuthenticationException exception) {
        if (exceptionResolver.resolveException(request, response, null, keySourceFailure) == null) {
            throw exception;
        }
    }

    private static Optional<RemoteKeySourceException> keySourceFailure(Throwable exception) {
        return Stream.iterate(exception, Objects::nonNull, Throwable::getCause)
                .filter(RemoteKeySourceException.class::isInstance)
                .map(RemoteKeySourceException.class::cast)
                .findFirst();
    }
}
