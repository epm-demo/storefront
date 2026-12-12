package com.platform.storefront.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.RemoteKeySourceException;
import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

@ExtendWith(MockitoExtension.class)
class KeySourceAwareFailureHandlerTest {

    @Mock
    private HandlerExceptionResolver exceptionResolver;

    private KeySourceAwareFailureHandler failureHandler;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        failureHandler = new KeySourceAwareFailureHandler(exceptionResolver);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
    }

    @Test
    void onAuthenticationFailure_shouldResolveKeySourceFailure_whenJwkSetFetchFailed() throws Exception {
        var keySourceFailure = new RemoteKeySourceException("Couldn't retrieve JWK set", new IOException("timeout"));
        when(exceptionResolver.resolveException(request, response, null, keySourceFailure))
                .thenReturn(new ModelAndView());

        failureHandler.onAuthenticationFailure(request, response, jwkSetFetchFailure(keySourceFailure));

        verify(exceptionResolver).resolveException(eq(request), eq(response), isNull(), eq(keySourceFailure));
    }

    @Test
    void onAuthenticationFailure_shouldRethrow_whenNoResolverHandlesKeySourceFailure() {
        var keySourceFailure = new RemoteKeySourceException("Couldn't retrieve JWK set", new IOException("timeout"));
        var failure = jwkSetFetchFailure(keySourceFailure);

        assertThatThrownBy(() -> failureHandler.onAuthenticationFailure(request, response, failure))
                .isSameAs(failure);
    }

    @Test
    void onAuthenticationFailure_shouldAnswer401_whenTokenInvalid() throws Exception {
        failureHandler.onAuthenticationFailure(request, response, new InvalidBearerTokenException("Malformed token"));

        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).contains("invalid_token");
        verifyNoInteractions(exceptionResolver);
    }

    @Test
    void onAuthenticationFailure_shouldRethrow_whenServiceFailureNotCausedByKeySource() {
        var failure = new AuthenticationServiceException("Decoder failed", new JwtException("Unsupported key"));

        assertThatThrownBy(() -> failureHandler.onAuthenticationFailure(request, response, failure))
                .isSameAs(failure);
        verifyNoInteractions(exceptionResolver);
    }

    private static AuthenticationServiceException jwkSetFetchFailure(RemoteKeySourceException keySourceFailure) {
        return new AuthenticationServiceException("An error occurred while attempting to decode the Jwt",
                new JwtException("Couldn't retrieve JWK set", keySourceFailure));
    }
}
